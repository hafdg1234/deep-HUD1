package com.hudlab.diag;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 极简 QNX telnet 探针：连 192.168.10.1:23，试 root/root、root/717，
 * 然后跑几条只读命令（含 pps —— 车辆信号来自 PPS，是油耗/车速的潜在来源）。
 * 只读，不改任何文件。
 */
public class TelnetProbe {

    private static final int IAC = 255, DONT = 254, DO = 253, WONT = 252, WILL = 251, SB = 250, SE = 240;

    private Socket sock;
    private InputStream in;
    private OutputStream out;

    public void run(final String host, final int port) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    doRun(host, port);
                } catch (Throwable t) {
                    XLog.line("telnet 失败: " + t);
                } finally {
                    close();
                }
            }
        }, "telnet").start();
    }

    private void doRun(String host, int port) throws Exception {
        XLog.line("telnet 连接 " + host + ":" + port + " ...");
        sock = new Socket();
        sock.connect(new InetSocketAddress(host, port), 3000);
        sock.setSoTimeout(300);
        in = sock.getInputStream();
        out = sock.getOutputStream();

        String banner = readFor(900);
        XLog.line("BANNER: " + oneLine(banner));

        if (banner.toLowerCase().contains("login")) {
            write("root\r\n");
            String p = readFor(900);
            XLog.line("登录应答: " + oneLine(p));
            if (p.toLowerCase().contains("assword")) {
                write("root\r\n");
                String r = readFor(1200);
                if (r.isEmpty()) {
                    write("717\r\n");
                    r = readFor(1200);
                }
                XLog.line("口令后: " + oneLine(r));
            }
        }

        String[] cmds = {
                "id",
                "uname -a",
                "ls -l /persistence/hud_overlay",
                "ls /proc/boot | grep -i -E 'pps|slay|hmi' | head -30",
                "pidin | grep -i -E 'hud|pps|screen' | head -20",
                "which pps; ls /usr/bin | grep -i pps | head",
                "exit"
        };
        for (String c : cmds) {
            XLog.line("$ " + c);
            write(c + "\r\n");
            String r = readFor(1200);
            if (!r.isEmpty()) XLog.line("  " + r.replace("\r", "").replaceAll("\\n+$", "").replace("\n", "\n  "));
        }
    }

    private void write(String s) throws Exception {
        out.write(s.getBytes("UTF-8"));
        out.flush();
    }

    /** 读一段时间内的所有输出，并处理 IAC 协商 */
    private String readFor(long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        StringBuilder sb = new StringBuilder();
        byte[] buf = new byte[2048];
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
                        if (cmd == WILL || cmd == DO) {
                            if (i + 2 < n) {
                                int opt = buf[i + 2] & 0xFF;
                                try {
                                    out.write(new byte[]{(byte) IAC, (byte) (cmd == WILL ? DONT : WONT), (byte) opt});
                                    out.flush();
                                } catch (Throwable ignored) {}
                                i += 2;
                            }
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
                if (b >= 32 || b == '\n' || b == '\r' || b == 27) sb.append((char) b);
            }
            if (sb.length() > 20000) break;
        }
        return sb.toString();
    }

    private static String oneLine(String s) {
        String t = s.replace("\r", "").replace("\n", " | ");
        return t.length() > 300 ? t.substring(0, 300) + "…" : t;
    }

    private void close() {
        try { if (sock != null) sock.close(); } catch (Throwable ignored) {}
    }
}
