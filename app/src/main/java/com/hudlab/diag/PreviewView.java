package com.hudlab.diag;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** 480x240 预览：显示渲染结果 + 安全区/底板区域框 */
public class PreviewView extends View {

    private Bitmap bmp;
    private HudConfig cfg;
    private final Paint img = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint();
    private final RectF dst = new RectF();

    public PreviewView(Context c) {
        super(c);
        init();
    }

    public PreviewView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    private void init() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.5f);
        label.setTextSize(9);
        label.setColor(0xFF9FE8B0);
        bg.setColor(0xFF14181D);
    }

    public void show(Bitmap b, HudConfig c) {
        this.bmp = b;
        this.cfg = c;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(0, 0, getWidth(), getHeight(), bg);
        if (bmp == null || cfg == null) return;

        float scale = Math.min(getWidth() / 480f, getHeight() / 240f);
        float w = 480 * scale, h = 240 * scale;
        float ox = (getWidth() - w) / 2f, oy = (getHeight() - h) / 2f;
        dst.set(ox, oy, ox + w, oy + h);

        // 棋盘格底，便于看清透明区域
        Paint chk = new Paint();
        int cell = 12;
        for (int y = 0; y < h; y += cell) {
            for (int x = 0; x < w; x += cell) {
                boolean odd = ((x / cell) + (y / cell)) % 2 == 0;
                chk.setColor(odd ? 0xFF1B2026 : 0xFF232A31);
                canvas.drawRect(ox + x, oy + y,
                        Math.min(ox + x + cell, ox + w), Math.min(oy + y + cell, oy + h), chk);
            }
        }
        canvas.drawBitmap(bmp, null, dst, img);

        // 安全区（态势感知）：红虚线
        line.setColor(0xFFFF5A5A);
        line.setPathEffect(new DashPathEffect(new float[]{5, 4}, 0));
        canvas.drawRect(ox + cfg.safeRightX * scale, oy,
                ox + cfg.bandVertX1 * scale, oy + cfg.bandRightY * scale, line);

        // ACC 区：橙虚线
        line.setColor(0xFFFFB020);
        canvas.drawRect(ox + cfg.bandVertX1 * scale, oy,
                ox + 480 * scale, oy + cfg.bandVertY * scale, line);

        // 底板边界：绿实线
        line.setColor(0xFF3FD07F);
        line.setPathEffect(null);
        canvas.drawLine(ox, oy + cfg.bandY * scale, ox + cfg.bandX2 * scale, oy + cfg.bandY * scale, line);
        canvas.drawLine(ox + cfg.bandRightX1 * scale, oy + cfg.bandRightY * scale,
                ox + 480 * scale, oy + cfg.bandRightY * scale, line);
        canvas.drawLine(ox + cfg.bandVertX1 * scale, oy + cfg.bandVertY * scale,
                ox + 480 * scale, oy + cfg.bandVertY * scale, line);

        canvas.drawText("SR " + cfg.safeRightX + ".." + cfg.bandVertX1,
                ox + cfg.safeRightX * scale + 4, oy + 12, label);
        canvas.drawText("ACC", ox + cfg.bandVertX1 * scale + 4, oy + cfg.bandVertY * scale - 4, label);
    }
}
