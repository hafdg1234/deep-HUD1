package com.hudlab.diag;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 极简 QNX telnet 探针：连 192.168.10.1:23，正确走 login/password 流程，
 * 试 root/root 与 root/717，然后跑几条只读命令（重点：pps 是否存在）。
 */
public class TelnetProbe {

    private static final int IAC = 255, DONT = 254, DO = 253, WONT = 252, WILL = 251, SB = 250, SE = 240;

    private Socket sock;
    private InputStream in;
    private OutputStream out;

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
        XLog.line("telnet 连接 " + host + ":" + port + " ...");
        sock = new Socket();
        sock.connect(new InetSocketAddress(host, port), 3000);
        sock.setSoTimeout(250);
        in = sock.getInputStream();
        out = sock.getOutputStream();

        String acc = readFor(1200);
        XLog.line("BANNER: " + oneLine(acc));

        // 等 login: 提示（有的机器 banner 与 login 分两段）
        if (!acc.toLowerCase().contains("login:")) acc += readFor(1200);

        boolean logged = false;
        String[] passes = {"root", "717", "qnx", "public"};
        for (int attempt = 0; attempt < 2 && !logged; attempt++) {
            if (!acc.toLowerCase().contains("login:")) {
                XLog.line("没等到 login: 提示，原始输出: " + oneLine(acc));
                break;
            }
            write("\r\nroot\r\n");
            String p = readFor(1500);
            XLog.line("login 后: " + oneLine(p));
            if (p.toLowerCase().contains("assword") || p.toLowerCase().contains("password")) {
                for (String pw : passes) {
                    write(pw + "\r\n");
                    String r = readFor(1500);
                    if (isShell(r)) {
                        XLog.line("登录成功，口令 = " + pw);
                        logged = true;
                        acc = r;
                        break;
                    }
                    XLog.line("口令 " + pw + " -> " + oneLine(r));
                    if (!(r.toLowerCase().contains("login:") || r.toLowerCase().contains("incorrect"))) break;
                }
            }
        }

        if (!logged) {
            XLog.line("telnet 未登录成功（口令未知或不允许），后续命令跳过");
            return;
        }

        String[] cmds = {
                "id",
                "uname -a",
                "ls -l /persistence/hud_overlay",
                "which pps",
                "ls /proc/boot | head -40",
                "mount | grep -i -E 'pps|fs' | head -10",
                "pidin | grep -i -E 'hud|pps|screen|can' | head -20",
                "exit"
        };
        for (String c : cmds) {
            XLog.line("$ " + c);
            write(c + "\r\n");
            String r = readFor(1400);
            if (!r.isEmpty()) {
                String clean = r.replace("\r", "").replaceAll("\\n{3,}", "\n\n");
                XLog.line("  " + clean.replace("\n", "\n  "));
            }
        }
    }

    private boolean isShell(String s) {
        if (s == null) return false;
        String t = s.toLowerCase();
        if (t.contains("incorrect")) return false;
        return t.contains("#") || t.contains("$ ") || t.contains("sh ");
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
                if (b == '\n' || b == '\r' || (b >= 32 && b < 127)) sb.append((char) b);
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
