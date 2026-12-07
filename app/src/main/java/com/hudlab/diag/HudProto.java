package com.hudlab.diag;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * hud_overlay 的 UDP 协议打包（端口 9508，小端）
 *
 * HUDH  12B  心跳探活
 * HUD1  44B  灯 / 车道状态（本 App 只用来做 keepalive 和灯探针）
 * HUDI  30B 头 + ≤1200B PNG 分片
 */
public class HudProto {

    public static final int MAGIC_HUD1 = 0x31445548; // "HUD1"
    public static final int MAGIC_HUDH = 0x48445548; // "HUDH"
    public static final int MAGIC_HUDI = 0x49445548; // "HUDI"

    private static void u8(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
    }

    private static void u16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
    }

    private static void u32(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
        o.write((v >> 16) & 0xFF);
        o.write((v >>> 24) & 0xFF);
    }

    /** HUDH 心跳请求：12 字节 */
    public static byte[] hudh() {
        ByteArrayOutputStream o = new ByteArrayOutputStream(12);
        u32(o, MAGIC_HUDH);
        u16(o, 1);
        u16(o, 1);
        u8(o, 1);
        u8(o, 0);
        u8(o, 0);
        u8(o, 0);
        return o.toByteArray();
    }

    /**
     * HUD1 状态帧（44 字节）
     *
     * @param lights 每盏灯 4 字节：{color, dir, countdown<=65535}
     * @param lanes  车道 icon id，255 = 空；长度自动补到 10
     */
    public static byte[] hud1(int seq, int mode, int[][] lights, int[] lanes, int originX, int originY) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(44);
        u32(o, MAGIC_HUD1);
        u16(o, 3);
        u16(o, seq & 0xFFFF);

        int nLights = lights == null ? 0 : Math.min(lights.length, 4);
        u8(o, mode);
        u8(o, nLights);
        u8(o, 0); // n_lanes：走 HUDI 整图时必须为 0
        u8(o, 0);

        for (int i = 0; i < 4; i++) {
            if (i < nLights && lights[i] != null) {
                u8(o, lights[i][0]);
                u8(o, lights[i][1]);
                u16(o, Math.max(0, lights[i][2]));
            } else {
                u8(o, 0);
                u8(o, 0);
                u16(o, 0);
            }
        }

        for (int i = 0; i < 10; i++) {
            int id = 255;
            if (lanes != null && i < lanes.length) id = lanes[i];
            u8(o, id & 0xFF);
        }

        u16(o, 0);
        u16(o, originX & 0xFFFF);
        u16(o, originY & 0xFFFF);
        return o.toByteArray();
    }

    /** 空帧 / keepalive：mode=1、无灯无车道 */
    public static byte[] hud1Empty(int seq) {
        return hud1(seq, 1, null, null, 240, 120);
    }

    /** 清屏：mode=0 */
    public static byte[] hud1Clear(int seq) {
        return hud1(seq, 0, null, null, 0, 0);
    }

    private static byte[] hudiHeader(int session, int x, int y, int w, int h,
                                    int clear, int chunkIndex, int totalChunks,
                                    int payloadLen, int totalLen) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(30);
        u32(o, MAGIC_HUDI);
        u16(o, 1);              // 版本，必须 =1
        u16(o, session & 0xFFFF); // 同一张图所有分片必须相同
        u16(o, x & 0xFFFF);
        u16(o, y & 0xFFFF);
        u16(o, w & 0xFFFF);
        u16(o, h & 0xFFFF);
        u8(o, 1);               // flag，必须 =1
        u8(o, clear);
        u16(o, chunkIndex & 0xFFFF);
        u16(o, totalChunks & 0xFFFF);
        u16(o, payloadLen & 0xFFFF); // 本片长度，≤1200
        u16(o, 0);
        u32(o, totalLen);       // 整图长度，各片一致
        return o.toByteArray();
    }

    /** 把整张 PNG 切成 HUDI 分片 */
    public static List<byte[]> hudiChunks(byte[] png, int session, int x, int y, int w, int h, int chunk) {
        List<byte[]> out = new ArrayList<byte[]>();
        if (chunk <= 0) chunk = 1200;
        int totalLen = png.length;
        int totalChunks = (totalLen + chunk - 1) / chunk;
        if (totalChunks > 0xFFFF) totalChunks = 0xFFFF;
        for (int i = 0; i < totalChunks; i++) {
            int off = i * chunk;
            int len = Math.min(chunk, totalLen - off);
            byte[] hdr = hudiHeader(session, x, y, w, h, 0, i, totalChunks, len, totalLen);
            byte[] pkt = new byte[hdr.length + len];
            System.arraycopy(hdr, 0, pkt, 0, hdr.length);
            System.arraycopy(png, off, pkt, hdr.length, len);
            out.add(pkt);
        }
        return out;
    }

    /** 清空贴图：clear=1，无 payload */
    public static byte[] hudiClear(int session) {
        return hudiHeader(session, 0, 0, 0, 0, 1, 0, 0, 0, 0);
    }
}
