package com.hudlab.diag;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 极简 QNX telnet 探针。
 * 两种模式：
 *   普通：看 uname / hud_overlay 二进制
 *   PPS：探索 /pps 命名空间与 pps 工具用法（油耗/车速的唯一非提权来源）
 * 注意：这台 QNX 没有 head/tail/id，命令里不能用。
 */
public class TelnetProbe {

    private static final int IAC = 255, DONT = 254, DO = 253, WONT = 252, WILL = 251, SB = 250, SE = 240;

    private Socket sock;
    private InputStream in;
    private OutputStream out;
    private final boolean ppsMode;

    public TelnetProbe() {
        this.ppsMode = false;
    }

    public TelnetProbe(boolean ppsMode) {
        this.ppsMode = ppsMode;
    }

    public void run(final String host, final int port) {
        new Thread(new Runnable() {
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
        XLog.line("telnet 连接 " + host + ":" + port + (ppsMode ? "（PPS 模式）" : ""));
        sock = new Socket();
        sock.connect(new InetSocketAddress(host, port), 3000);
        sock.setSoTimeout(250);
        in = sock.getInputStream();
        out = sock.getOutputStream();

        String acc = readFor(1200);
        XLog.line("BANNER: " + oneLine(acc));
        if (!acc.toLowerCase().contains("login:")) acc += readFor(1500);

        boolean logged = false;
        String[] passes = {"root", "717", "qnx", "public"};
        for (int attempt = 0; attempt < 2 && !logged; attempt++) {
            if (!acc.toLowerCase().contains("login:")) {
                XLog.line("没等到 login: 提示");
                break;
            }
            write("\r\nroot\r\n");
            String p = readFor(1500);
            if (p.toLowerCase().contains("assword")) {
                for (String pw : passes) {
                    write(pw + "\r\n");
                    String r = readFor(1500);
                    if (isShell(r)) {
                        XLog.line("登录成功，口令 = " + pw);
                        logged = true;
                        break;
                    }
                    if (!(r.toLowerCase().contains("login:") || r.toLowerCase().contains("incorrect"))) break;
                }
            }
        }
        if (!logged) {
            XLog.line("telnet 未登录成功");
            return;
        }

        String[] cmds = ppsMode ? new String[]{
                "uname -a",
                "find /pps",
                "ls /pps/hud",
                "ls /pps/telltale",
                "ls /pps/dynamicData",
                "cat /pps/hud & sleep 2; slay -f cat; echo SNAP_HUD",
                "cat /pps/telltale & sleep 2; slay -f cat; echo SNAP_TELLTALE",
                "cat /pps/dynamicData & sleep 2; slay -f cat; echo SNAP_DYN",
                "cat /pps/clusterConfig & sleep 2; slay -f cat; echo SNAP_CLUSTER",
                "cat /pps/activeInd & sleep 2; slay -f cat; echo SNAP_ACTIVE",
                "exit"
        } : new String[]{
                "uname -a",
                "ls -l /persistence/hud_overlay",
                "which pps",
                "exit"
        };

        for (String c : cmds) {
            XLog.line("$ " + c);
            write(c + "\r\n");
            String r = readFor(ppsMode ? 2600 : 1600);
            if (!r.isEmpty()) {
                XLog.line("  " + r.replace("\r", "").replaceAll("\\n{3,}", "\n\n").replace("\n", "\n  "));
            }
        }
    }

    private boolean isShell(String s) {
        if (s == null) return false;
        String t = s.toLowerCase();
        if (t.contains("incorrect")) return false;
        return t.contains("#") || t.contains("$ ");
    }

    private void write(String s) throws Exception {
        out.write(s.getBytes("UTF-8"));
        out.flush();
    }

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
                if (b == '\n' || b == '\r' || (b >= 32 && b < 127)) sb.append((char) b);
            }
            if (sb.length() > 30000) break;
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
