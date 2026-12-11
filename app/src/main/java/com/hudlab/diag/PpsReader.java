package com.hudlab.diag;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 车辆信号读取：telnet 登录 QNX，后台循环打印 /pps/dynamicData，
 * 逐行解析 KEY:type:value 喂给 AmapState。
 * 油量 / 续航 / 瞬时油耗 / 表速 / 电子眼限速 全部来自这里。
 */
public class PpsReader {

    private static final int IAC = 255, DONT = 254, DO = 253, WONT = 252, WILL = 251, SB = 250, SE = 240;

    private final AmapState state;
    private volatile boolean running;
    private volatile String host = "192.168.10.1";
    private volatile int port = 23;
    private Thread thread;
    private Socket sock;
    private volatile boolean loginOk;

    public PpsReader(AmapState state) {
        this.state = state;
    }

    public boolean isLoginOk() {
        return loginOk;
    }

    public void start(String h, int p) {
        host = h;
        port = p;
        if (running) return;
        running = true;
        thread = new Thread(new Runnable() {
            public void run() {
                loop();
            }
        }, "pps-reader");
        thread.start();
    }

    public void stop() {
        running = false;
        close();
    }

    private void loop() {
        while (running) {
            try {
                session();
            } catch (Throwable t) {
                loginOk = false;
                XLog.line("PPS 会话断开: " + t.getMessage());
            }
            close();
            sleep(4000);
        }
    }

    private void session() throws Exception {
        XLog.line("PPS 连接 " + host + ":" + port);
        sock = new Socket();
        sock.connect(new InetSocketAddress(host, port), 4000);
        sock.setSoTimeout(400);
        InputStream in = sock.getInputStream();
        OutputStream out = sock.getOutputStream();

        String acc = readFor(in, out, 1200);
        if (!acc.toLowerCase().contains("login:")) acc += readFor(in, out, 1500);
        if (!acc.toLowerCase().contains("login:")) throw new Exception("没等到 login 提示");

        out.write("\r\nroot\r\n".getBytes("UTF-8"));
        out.flush();
        String p = readFor(in, out, 1500);
        if (!p.toLowerCase().contains("assword")) throw new Exception("没等到 password 提示");
        out.write("root\r\n".getBytes("UTF-8"));
        out.flush();
        String r = readFor(in, out, 1500);
        if (!r.contains("#")) throw new Exception("口令被拒");

        loginOk = true;
        XLog.line("PPS 已登录，开始读 /pps/dynamicData");

        // 单次 cat 就能持续输出属性变化（PPS 订阅语义），不用循环+slay
        out.write("cat /pps/dynamicData\r\n".getBytes("UTF-8"));
        out.flush();

        StringBuilder buf = new StringBuilder();
        byte[] b = new byte[4096];
        long lastLog = 0;
        long lastData = System.currentTimeMillis();
        while (running) {
            int n;
            try {
                n = in.read(b);
            } catch (java.net.SocketTimeoutException e) {
                // 8 秒没有任何属性行 → 会话可能卡死，重连
                if (System.currentTimeMillis() - lastData > 8000) {
                    throw new Exception("PPS 8s 无数据，重连");
                }
                continue;
            }
            if (n < 0) throw new Exception("连接关闭");
            lastData = System.currentTimeMillis();
            for (int i = 0; i < n; i++) {
                char c = (char) (b[i] & 0xFF);
                if (c == '\n' || c == '\r') {
                    if (buf.length() > 0) {
                        handle(buf.toString());
                        buf.setLength(0);
                    }
                } else if (c == (char) IAC) {
                    // 简化：忽略协商字节
                } else if (c >= 32 || c == 9) {
                    buf.append(c);
                }
                if (buf.length() > 4000) buf.setLength(0);
            }
            long now = System.currentTimeMillis();
            if (now - lastLog > 30000) {
                lastLog = now;
                XLog.line("PPS 存活 值数=" + state.ppsCount
                        + " 油=" + fmt(state.fuelL) + "% 续航=" + fmt(state.dteKm)
                        + "km 瞬时=" + fmt(state.ifeLH) + " 表速=" + fmt(state.vSpeed)
                        + " 限速=" + state.vSpeedLimit);
            }
        }
    }

    private static String fmt(float v) {
        return v < 0 ? "--" : String.format(java.util.Locale.US, "%.1f", v);
    }

    /** 行格式：Key:type:value */
    private void handle(String line) {
        int c1 = line.indexOf(':');
        if (c1 <= 0) return;
        int c2 = line.indexOf(':', c1 + 1);
        if (c2 < 0) return;
        String key = line.substring(0, c1);
        String type = line.substring(c1 + 1, c2);
        if (!type.equals("int") && !type.equals("float") && !type.equals("bool")
                && !type.equals("string")) return;
        String val = line.substring(c2 + 1);
        state.applyPps(key, val);
    }

    private String readFor(InputStream in, OutputStream out, long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        StringBuilder sb = new StringBuilder();
        byte[] buf = new byte[1024];
        while (System.currentTimeMillis() < end) {
            int n;
            try {
                n = in.read(buf);
            } catch (java.net.SocketTimeoutException e) {
                continue;
            }
            if (n < 0) break;
            for (int i = 0; i < n; i++) {
                int b = buf[i] & 0xFF;
                if (b == IAC) {
                    if (i + 1 < n) {
                        int cmd = buf[i + 1] & 0xFF;
                        if ((cmd == WILL || cmd == DO) && i + 2 < n) {
                            int opt = buf[i + 2] & 0xFF;
                            try {
                                out.write(new byte[]{(byte) IAC, (byte) (cmd == WILL ? DONT : WONT), (byte) opt});
                                out.flush();
                            } catch (Throwable ignored) {}
                            i += 2;
                        } else if (cmd == SB) {
                            while (i < n - 1) {
                                if ((buf[i] & 0xFF) == IAC && (buf[i + 1] & 0xFF) == SE) { i++; break; }
                                i++;
                            }
                        } else {
                            i++;
                        }
                    }
                    continue;
                }
                if (b == '\n' || b == '\r' || (b >= 32 && b < 127)) sb.append((char) b);
            }
            if (sb.length() > 8000) break;
        }
        return sb.toString();
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (Throwable ignored) {}
    }

    private void close() {
        try { if (sock != null) sock.close(); } catch (Throwable ignored) {}
        sock = null;
    }
}
