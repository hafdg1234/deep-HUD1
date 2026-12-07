package com.hudlab.diag;

import android.content.Context;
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
            FileOutputStream o = null;
            try {
                o = new FileOutputStream(file, true);
                o.write((t + "\n").getBytes("UTF-8"));
            } catch (Throwable ignored) {
            } finally {
                try { if (o != null) o.close(); } catch (Throwable ignored) {}
            }
        }
        Listener l = listener;
        if (l != null) {
            try { l.onLine(t); } catch (Throwable ignored) {}
        }
    }

    /** 分块写大段文本（用于 dump bundle） */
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
