package com.hudlab.diag;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

import java.util.Set;

/** 抓高德车机版的动态广播：喂给 AmapState，可选把原始 extras 写日志 */
public class NaviSniffer {

    public static final String AMAP_PKG = "com.autonavi.amapauto";

    private final Context ctx;
    private final AmapState state;
    private volatile boolean running;
    private volatile boolean verbose = false;
    private int count;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!running || intent == null) return;
            count++;
            try {
                state.onIntent(intent);
            } catch (Throwable t) {
                XLog.line("解析广播异常: " + t);
            }
            if (verbose) {
                try {
                    dump(intent);
                } catch (Throwable t) {
                    XLog.line("dump 异常: " + t);
                }
            }
        }
    };

    public NaviSniffer(Context ctx, AmapState state) {
        this.ctx = ctx;
        this.state = state;
    }

    public boolean isRunning() {
        return running;
    }

    public void setVerbose(boolean v) {
        verbose = v;
        XLog.line("广播原始 dump = " + v);
    }

    public int count() {
        return count;
    }

    public void start() {
        if (running) return;
        IntentFilter f = new IntentFilter();
        f.addAction("AUTONAVI_STANDARD_BROADCAST_SEND");
        f.addAction("NAVITOOL_CRUISE_TRAFFIC_LIGHTS");
        try {
            ctx.registerReceiver(receiver, f);
            running = true;
            XLog.line("广播接收已启动");
            request(10062);
            request(10061);
        } catch (Throwable t) {
            XLog.line("注册广播失败: " + t);
        }
    }

    public void stop() {
        if (!running) return;
        try { ctx.unregisterReceiver(receiver); } catch (Throwable ignored) {}
        running = false;
        XLog.line("广播接收已停止，共 " + count + " 条");
    }

    public void request(int keyType) {
        try {
            Intent i = new Intent("AUTONAVI_STANDARD_BROADCAST_RECV");
            i.putExtra("KEY_TYPE", keyType);
            i.setPackage(AMAP_PKG);
            ctx.sendBroadcast(i);

            Intent j = new Intent("AUTONAVI_STANDARD_BROADCAST_RECV");
            j.putExtra("KEY_TYPE", keyType);
            ctx.sendBroadcast(j);
        } catch (Throwable t) {
            XLog.line("请求 KEY_TYPE=" + keyType + " 失败: " + t);
        }
    }

    private void dump(Intent intent) {
        StringBuilder sb = new StringBuilder();
        sb.append("action=").append(intent.getAction());
        int keyType = intent.getIntExtra("KEY_TYPE", Integer.MIN_VALUE);
        sb.append(" KEY_TYPE=").append(keyType);

        Bundle b = intent.getExtras();
        if (b != null) {
            Set<String> keys = b.keySet();
            for (String k : keys) {
                if ("KEY_TYPE".equals(k)) continue;
                Object v = b.get(k);
                sb.append("\n    ").append(k).append(" = ");
                if (v instanceof byte[]) {
                    byte[] arr = (byte[]) v;
                    String s;
                    try { s = new String(arr, "UTF-8"); } catch (Throwable t) { s = ""; }
                    sb.append("byte[").append(arr.length).append("] ").append(preview(s));
                } else {
                    sb.append(preview(String.valueOf(v)));
                }
            }
        }
        XLog.line(sb.toString());
    }

    private static String preview(String s) {
        if (s == null) return "null";
        String t = s.replace('\n', ' ').replace('\r', ' ');
        if (t.length() > 400) t = t.substring(0, 400) + "…";
        return t;
    }
}
