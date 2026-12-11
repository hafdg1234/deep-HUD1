package com.hudlab.diag;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;

/**
 * 截获「高德带 HUD」推给 hud_overlay 的 HUDI 整图。
 * 用法：车机上把高德 uid 发往 192.168.10.1:9508 的 UDP 重定向到本机 9600，
 * 本类收到分片后拼回 PNG 并解码，供渲染层裁出地图小窗/车道图。
 *
 * iptables（车机 root shell）：
 *   U=$(pm list packages -U | grep -i autonavi | sed 's/.*uid://')
 *   iptables -t nat -I OUTPUT 1 -p udp -d 192.168.10.1 --dport 9508 \
 *     -m owner --uid-owner $U -j REDIRECT --to-ports 9600
 */
public class HudSniffer {

    private final int port;
    private volatile boolean running;
    private DatagramSocket sock;

    // 拼图状态
    private byte[] png;
    private int session = -1;
    private int totalLen = -1;
    private int totalChunks = -1;
    private int gotChunks;
    private boolean[] seen;

    private volatile Bitmap lastFrame;
    private volatile int frames;
    private volatile long lastFrameTs;

    public HudSniffer(int port) {
        this.port = port;
    }

    public Bitmap lastFrame() {
        return lastFrame;
    }

    public int frames() {
        return frames;
    }

    public long ageMs() {
        return lastFrameTs == 0 ? -1 : System.currentTimeMillis() - lastFrameTs;
    }

    public void start() {
        if (running) return;
        running = true;
        new Thread(new Runnable() {
            public void run() {
                loop();
            }
        }, "hud-sniffer").start();
    }

    public void stop() {
        running = false;
        try { if (sock != null) sock.close(); } catch (Throwable ignored) {}
    }

    private void loop() {
        try {
            sock = new DatagramSocket(null);
            sock.setReuseAddress(true);
            sock.bind(new InetSocketAddress(port));
            XLog.line("HUD 嗅探已监听 " + port + "（等 高德 HUDI 重定向）");
        } catch (Throwable t) {
            XLog.line("HUD 嗅探监听失败: " + t);
            return;
        }
        byte[] b = new byte[2048];
        DatagramPacket p = new DatagramPacket(b, b.length);
        while (running) {
            try {
                sock.receive(p);
                handle(p.getData(), p.getLength());
            } catch (Throwable t) {
                if (!running) break;
            }
        }
    }

    private void handle(byte[] d, int len) {
        if (len < 12) return;
        int magic = (d[0] & 0xFF) | ((d[1] & 0xFF) << 8) | ((d[2] & 0xFF) << 16) | ((d[3] & 0xFF) << 24);
        if (magic != HudProto.MAGIC_HUDI) return;   // 只关心整图
        if (len < 30) return;

        int sess = u16(d, 6);
        int clear = d[0x11] & 0xFF;
        if ((clear & 1) != 0) {
            lastFrame = null;
            return;
        }
        int idx = u16(d, 0x12);
        int cnt = u16(d, 0x14);
        int payloadLen = u16(d, 0x16);
        int total = (int) u32(d, 0x1a);
        if (payloadLen <= 0 || payloadLen > 1200 || total <= 0 || total > 0x40000) return;
        if (cnt <= 0 || idx >= cnt) return;

        if (sess != session || total != totalLen || cnt != totalChunks) {
            session = sess;
            totalLen = total;
            totalChunks = cnt;
            gotChunks = 0;
            png = new byte[total];
            seen = new boolean[cnt];
        }
        int off = idx * 1200;
        if (off + payloadLen > total) return;
        if (!seen[idx]) {
            seen[idx] = true;
            gotChunks++;
        }
        System.arraycopy(d, 30, png, off, payloadLen);

        if (gotChunks >= totalChunks) {
            try {
                Bitmap bmp = BitmapFactory.decodeByteArray(png, 0, totalLen);
                if (bmp != null) {
                    lastFrame = bmp;
                    lastFrameTs = System.currentTimeMillis();
                    frames++;
                    if (frames <= 3 || frames % 50 == 0) {
                        XLog.line("截到高德 HUD 帧 #" + frames + " " + bmp.getWidth() + "x" + bmp.getHeight()
                                + " png=" + totalLen + "B");
                    }
                }
            } catch (Throwable ignored) {}
            png = null;
            seen = null;
            totalLen = -1;
            totalChunks = -1;
            gotChunks = 0;
        }
    }

    private static int u16(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    private static long u32(byte[] b, int o) {
        return (b[o] & 0xFFL) | ((b[o + 1] & 0xFFL) << 8) | ((b[o + 2] & 0xFFL) << 16) | ((b[o + 3] & 0xFFL) << 24);
    }
}
