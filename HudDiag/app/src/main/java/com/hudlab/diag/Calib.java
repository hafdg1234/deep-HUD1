package com.hudlab.diag;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

/** 480x240 测试画面：标定网格 / 彩条 / 定位块 */
public class Calib {

    public static final int W = 480;
    public static final int H = 240;

    private static Paint paint(int color, float size, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(Typeface.create("monospace", bold ? Typeface.BOLD : Typeface.NORMAL));
        return p;
    }

    private static Bitmap newCanvas() {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.TRANSPARENT);
        return b;
    }

    /** 20px 网格 + 坐标数字，其余全透明：用来量原厂元素位置 */
    public static Bitmap grid() {
        Bitmap b = newCanvas();
        Canvas c = new Canvas(b);

        Paint minor = paint(0x40FFFFFF, 10, false);
        minor.setStrokeWidth(1f);
        Paint major = paint(0x90FFFFFF, 10, false);
        major.setStrokeWidth(1f);
        Paint label = paint(0xFFFFFFFF, 10, true);
        Paint accent = paint(0xFFFFFFFF, 14, true);

        for (int x = 0; x <= W; x += 20) {
            boolean big = (x % 100 == 0);
            c.drawLine(x, 0, x, H, big ? major : minor);
            if (big) c.drawText(String.valueOf(x), x + 2, 12, label);
        }
        for (int y = 0; y <= H; y += 20) {
            boolean big = (y % 100 == 0);
            c.drawLine(0, y, W, y, big ? major : minor);
            if (big) c.drawText(String.valueOf(y), 2, y + 11, label);
        }

        // 中心十字
        c.drawLine(W / 2 - 20, H / 2, W / 2 + 20, H / 2, accent);
        c.drawLine(W / 2, H / 2 - 20, W / 2, H / 2 + 20, accent);
        c.drawText("240,120", W / 2 + 6, H / 2 - 6, label);

        // 四角定位块
        Paint box = paint(0xFFFFFFFF, 10, false);
        c.drawRect(0, 0, 16, 16, box);
        c.drawRect(W - 16, 0, W, 16, box);
        c.drawRect(0, H - 16, 16, H, box);
        c.drawRect(W - 16, H - 16, W, H, box);

        c.drawText("HudDiag 480x240 grid20", 170, H - 6, label);
        return b;
    }

    /** 竖向彩条，全覆盖：验证颜色与通道顺序 */
    public static Bitmap bars() {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int[] colors = {Color.RED, Color.GREEN, Color.BLUE, Color.CYAN,
                Color.MAGENTA, Color.YELLOW, Color.WHITE, Color.BLACK};
        int bw = W / colors.length;
        Paint p = new Paint();
        for (int i = 0; i < colors.length; i++) {
            p.setColor(colors[i]);
            c.drawRect(i * bw, 0, (i + 1) * bw, H, p);
        }
        Paint t = paint(Color.WHITE, 14, true);
        c.drawText("bars", 6, 18, t);
        return b;
    }

    /**
     * 定位块：只在四角、中心、四边中点画小块，其余全透明。
     * 风挡上能同时看到原厂画面 → 一次拍照就能量出原厂元素的坐标。
     */
    public static Bitmap locators() {
        Bitmap b = newCanvas();
        Canvas c = new Canvas(b);
        Paint w = paint(0xFFFFFFFF, 10, false);
        w.setStrokeWidth(2f);

        // 1px 外框
        c.drawRect(0, 0, W - 1, H - 1, w);
        // 四角 L 形
        int L = 24;
        c.drawLine(0, 0, L, 0, w); c.drawLine(0, 0, 0, L, w);
        c.drawLine(W - L, 0, W - 1, 0, w); c.drawLine(W - 1, 0, W - 1, L, w);
        c.drawLine(0, H - 1, L, H - 1, w); c.drawLine(0, H - L, 0, H - 1, w);
        c.drawLine(W - L, H - 1, W - 1, H - 1, w); c.drawLine(W - 1, H - L, W - 1, H - 1, w);
        // 四边中点
        c.drawRect(W / 2 - 3, 0, W / 2 + 3, 10, w);
        c.drawRect(W / 2 - 3, H - 10, W / 2 + 3, H, w);
        c.drawRect(0, H / 2 - 3, 10, H / 2 + 3, w);
        c.drawRect(W - 10, H / 2 - 3, W, H / 2 + 3, w);
        // 中心
        c.drawRect(W / 2 - 5, H / 2 - 5, W / 2 + 5, H / 2 + 5, w);

        Paint t = paint(0xFFFFFFFF, 12, true);
        c.drawText("480x240", W / 2 - 24, H / 2 - 10, t);
        return b;
    }

    /** 全透明（只用来清贴图前确认 alpha 通不通） */
    public static Bitmap transparent() {
        return newCanvas();
    }
}
