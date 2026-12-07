package com.hudlab.diag;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/**
 * 简单的 PNG 编码器（RGBA8 + 自适应行滤波 + zlib）
 * 不用 Bitmap.compress(PNG)：它对带 alpha 的平色图形压得很差，
 * 480x240 会编出 60KB+，按 1200B/片要发 50 多个 UDP 包。
 */
public class Png {

    public static byte[] encode(int[] argb, int w, int h) throws IOException {
        return encode(argb, w, h, false);
    }

    /**
     * 快路径：固定用 Up 滤镜（UI 逐行变化极小，Up 几乎总是最优），
     * zlib 降到 level 3。体积约 +15%，编码耗时约 -60%，用于动态帧。
     */
    public static byte[] encodeFast(int[] argb, int w, int h) throws IOException {
        return encode(argb, w, h, true);
    }

    private static byte[] encode(int[] argb, int w, int h, boolean fast) throws IOException {
        int stride = w * 4;
        byte[] raw = new byte[h * (stride + 1)];
        byte[] prev = new byte[stride];
        byte[] cur = new byte[stride];
        byte[] tmp;

        for (int y = 0; y < h; y++) {
            int base = y * w;
            for (int x = 0; x < w; x++) {
                int c = argb[base + x];
                int i = x * 4;
                cur[i] = (byte) ((c >> 16) & 0xFF);
                cur[i + 1] = (byte) ((c >> 8) & 0xFF);
                cur[i + 2] = (byte) (c & 0xFF);
                cur[i + 3] = (byte) ((c >>> 24) & 0xFF);
            }

            int bestF = 0;
            long bestCost = Long.MAX_VALUE;
            byte[] bestRow = null;
            if (fast) {
                bestF = (y == 0) ? 0 : 2;          // 首行 None，其余 Up
                bestRow = filter(bestF, cur, prev, stride);
            } else {
                // 只用 None/Sub/Up 三档（Paeth/Avg 对本项目的平色 UI 收益极小，却多两倍计算量）
                for (int f = 0; f < 3; f++) {
                    byte[] t = filter(f, cur, prev, stride);
                    long cost = cost(t);
                    if (cost < bestCost) {
                        bestCost = cost;
                        bestF = f;
                        bestRow = t;
                    }
                }
            }
            int off = y * (stride + 1);
            raw[off] = (byte) bestF;
            System.arraycopy(bestRow, 0, raw, off + 1, stride);

            tmp = prev;
            prev = cur;
            cur = tmp;
        }

        java.util.zip.Deflater d = new java.util.zip.Deflater(fast ? 3 : 9);
        d.setInput(raw);
        d.finish();
        byte[] zbuf = new byte[8192];
        java.io.ByteArrayOutputStream z = new java.io.ByteArrayOutputStream(raw.length / 2 + 64);
        while (!d.finished()) {
            int n = d.deflate(zbuf);
            if (n > 0) z.write(zbuf, 0, n);
            else break;
        }
        d.end();

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(z.size() + 256);
        out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

        byte[] ihdr = new byte[13];
        putInt(ihdr, 0, w);
        putInt(ihdr, 4, h);
        ihdr[8] = 8;   // bit depth
        ihdr[9] = 6;   // color type RGBA
        ihdr[10] = 0;
        ihdr[11] = 0;
        ihdr[12] = 0;
        chunk(out, "IHDR", ihdr);
        chunk(out, "IDAT", z.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) ((v >> 16) & 0xFF);
        b[off + 2] = (byte) ((v >> 8) & 0xFF);
        b[off + 3] = (byte) (v & 0xFF);
    }

    private static void chunk(java.io.ByteArrayOutputStream o, String type, byte[] data) {
        byte[] t = type.getBytes();
        byte[] len = new byte[4];
        putInt(len, 0, data.length);
        o.write(len, 0, 4);
        o.write(t, 0, t.length);
        o.write(data, 0, data.length);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(t);
        crc.update(data);
        byte[] c = new byte[4];
        putInt(c, 0, (int) crc.getValue());
        o.write(c, 0, 4);
    }

    private static byte[] filter(int type, byte[] cur, byte[] prev, int n) {
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            int a = i >= 4 ? (cur[i - 4] & 0xFF) : 0;
            int b = prev[i] & 0xFF;
            int c = i >= 4 ? (prev[i - 4] & 0xFF) : 0;
            int x = cur[i] & 0xFF;
            int v;
            switch (type) {
                case 1: v = x - a; break;
                case 2: v = x - b; break;
                case 3: v = x - ((a + b) >> 1); break;
                case 4: v = x - paeth(a, b, c); break;
                default: v = x; break;
            }
            out[i] = (byte) v;
        }
        return out;
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c;
        int pa = Math.abs(p - a);
        int pb = Math.abs(p - b);
        int pc = Math.abs(p - c);
        if (pa <= pb && pa <= pc) return a;
        if (pb <= pc) return b;
        return c;
    }

    /** 抽样估算代价：每 8 字节取一个，误差对选过滤档足够 */
    private static long cost(byte[] t) {
        long s = 0;
        for (int i = 0; i < t.length; i += 8) {
            int v = t[i];
            s += v < 0 ? -v : v;
        }
        return s;
    }
}
