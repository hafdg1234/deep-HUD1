package com.hudlab.diag;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.List;

/** UDP 发送 + 心跳探活 */
public class HudUdp {

    private final String host;
    private final int port;
    private DatagramSocket sock;
    private InetAddress addr;
    private long addrBackoffUntil = 0;

    public HudUdp(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** 只解析一次：之前每发一个包都 getByName()，16 片就是 16 次 DNS，单帧就 700ms */
    private InetAddress addr() throws Exception {
        if (addr != null) return addr;
        if (System.currentTimeMillis() < addrBackoffUntil) throw new Exception("地址解析退避中: " + host);
        try {
            addr = InetAddress.getByName(host);
            return addr;
        } catch (Exception e) {
            addrBackoffUntil = System.currentTimeMillis() + 5000;
            throw e;
        }
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    private DatagramSocket socket() throws Exception {
        if (sock == null || sock.isClosed()) {
            sock = new DatagramSocket();
        }
        return sock;
    }

    public synchronized void send(byte[] data) {
        try {
            DatagramPacket p = new DatagramPacket(data, data.length, addr(), port);
            socket().send(p);
        } catch (Throwable t) {
            XLog.line("UDP 发送失败: " + t.getMessage());
        }
    }

    public synchronized int sendAll(List<byte[]> list, int gapMs) {
        int ok = 0;
        try {
            InetAddress a = addr();
            for (byte[] b : list) {
                try {
                    DatagramPacket p = new DatagramPacket(b, b.length, a, port);
                    socket().send(p);
                    ok++;
                    if (gapMs > 0) Thread.sleep(gapMs);
                } catch (Throwable t) {
                    XLog.line("UDP 发送失败(片): " + t.getMessage());
                    break;
                }
            }
        } catch (Throwable t) {
            XLog.line("UDP 发送失败: " + t.getMessage());
        }
        return ok;
    }

    /** 发 HUDH 等 PONG，返回描述串 */
    public String probe() {
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setSoTimeout(500);
            byte[] q = HudProto.hudh();
            s.send(new DatagramPacket(q, q.length, addr(), port));
            byte[] buf = new byte[128];
            DatagramPacket r = new DatagramPacket(buf, buf.length);
            long t0 = System.currentTimeMillis();
            s.receive(r);
            long dt = System.currentTimeMillis() - t0;
            int magic = (buf[0] & 0xFF) | ((buf[1] & 0xFF) << 8)
                    | ((buf[2] & 0xFF) << 16) | ((buf[3] & 0xFF) << 24);
            int len = r.getLength();
            String hex = hex(buf, len);
            if (magic != HudProto.MAGIC_HUDH && magic != 0x53445548 /* HUDS */) {
                return "应答魔数不认识 magic=0x" + Integer.toHexString(magic)
                        + " len=" + len + " raw=" + hex;
            }
            int w = (buf[8] & 0xFF) | ((buf[9] & 0xFF) << 8);
            int h = (buf[10] & 0xFF) | ((buf[11] & 0xFF) << 8);
            return "PONG " + dt + "ms 屏=" + w + "x" + h + " len=" + len + " raw=" + hex;
        } catch (Throwable t) {
            return "无应答(" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")";
        } finally {
            try { if (s != null) s.close(); } catch (Throwable ignored) {}
        }
    }

    private static String hex(byte[] b, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, 32); i++) {
            sb.append(String.format("%02X ", b[i] & 0xFF));
        }
        return sb.toString().trim();
    }

    public synchronized void close() {
        try { if (sock != null) sock.close(); } catch (Throwable ignored) {}
        sock = null;
    }
}
