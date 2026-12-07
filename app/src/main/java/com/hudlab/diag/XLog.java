package com.hudlab.diag;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 统一日志：同时写 logcat、写文件、回调 UI */
public class XLog {

    public interface Listener {
        void onLine(String s);
    }

    private static File file;
    private static File mirror;
    private static Listener listener;
    private static final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat STAMP = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);

    public static synchronized void init(Context ctx) {
        if (file != null) return;
        try {
            File dir = ctx.getExternalFilesDir("logs");
            if (dir == null) dir = new File(ctx.getFilesDir(), "logs");
            if (!dir.exists()) dir.mkdirs();
            file = new File(dir, "hud_" + STAMP.format(new Date()) + ".log");
            // 同时镜像一份到 /sdcard/Download/HudDiag/，手机文件管理器/ADB 助手能直接拿
            try {
                File dl = new File(Environment.getExternalStorageDirectory(), "Download/HudDiag");
                if (!dl.exists()) dl.mkdirs();
                mirror = new File(dl, file.getName());
            } catch (Throwable ignored) {
                mirror = null;
            }
            line("=== HudDiag 启动 " + new Date() + " ===");
        } catch (Throwable t) {
            Log.e("HudDiag", "XLog.init", t);
        }
    }

    public static void setListener(Listener l) {
        listener = l;
    }

    public static String path() {
        return file == null ? "(未初始化)" : file.getAbsolutePath();
    }

    public static synchronized void line(String s) {
        String t = FMT.format(new Date()) + " " + s;
        Log.i("HudDiag", s);
        if (file != null) {
            write(file, t);
        }
        if (mirror != null) {
            write(mirror, t);
        }
        Listener l = listener;
        if (l != null) {
            try { l.onLine(t); } catch (Throwable ignored) {}
        }
    }

    private static void write(File f, String t) {
        FileOutputStream o = null;
        try {
            o = new FileOutputStream(f, true);
            o.write((t + "\n").getBytes("UTF-8"));
        } catch (Throwable ignored) {
        } finally {
            try { if (o != null) o.close(); } catch (Throwable ignored) {}
        }
    }

    /** 把本次日志复制到 Download/HudDiag/，返回路径；失败返回 null */
    public static String exportCopy() {
        try {
            if (file == null || !file.exists()) return null;
            File dl = new File(Environment.getExternalStorageDirectory(), "Download/HudDiag");
            if (!dl.exists()) dl.mkdirs();
            File out = new File(dl, file.getName());
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            FileOutputStream o = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            in.close();
            o.close();
            return out.getAbsolutePath();
        } catch (Throwable t) {
            Log.e("HudDiag", "exportCopy", t);
            return null;
        }
    }

    public static String mirrorPath() {
        return mirror == null ? "(无)" : mirror.getAbsolutePath();
    }
    public static void block(String title, String body) {
        line("---- " + title + " ----");
        if (body == null) {
            line("(null)");
            return;
        }
        String[] parts = body.split("\n");
        for (String p : parts) line("  " + p);
        line("---- /" + title + " ----");
    }
}
