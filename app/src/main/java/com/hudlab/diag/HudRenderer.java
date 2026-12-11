package com.hudlab.diag;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 480x240 全画布渲染：SU7 风格布局 */
public class HudRenderer {

    public static final int W = 480, H = 240;

    private static final int C_WHITE = 0xFFFFFFFF;
    private static final int C_DIM = 0xFF9AA4B2;
    private static final int C_GREEN = 0xFF35D07F;
    private static final int C_RED = 0xFFFF3B30;
    private static final int C_YELLOW = 0xFFFFC61A;
    private static final int C_BG = 0xFF07090C;

    private final Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
    private final Canvas canvas = new Canvas(bmp);

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numWide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Rect srcRect = new Rect();
    private final Paint imgPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap amapFrame;

    /** 高德整图（由 HudSniffer 截获），地图小窗从这里裁 */
    public void setAmapFrame(Bitmap b) {
        amapFrame = b;
    }
    private final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm", Locale.US);

    public HudRenderer() {
        stroke.setStyle(Paint.Style.STROKE);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        num.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        numWide.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        numWide.setTextAlign(Paint.Align.CENTER);
    }

    /** 渲染一帧，返回复用的 Bitmap */
    public Bitmap render(AmapState s, HudConfig c, int fuelPct) {
        canvas.drawColor(Color.TRANSPARENT);

        // 三块底板（不透明）：左区 / 右竖条 / 右下带
        drawBand(0, c.bandY, c.bandX2, c.bandAlpha);
        drawBand(c.bandVertX1, c.bandVertY, W, c.bandAlpha);
        drawBand(c.bandRightX1, c.bandRightY, c.bandRightX2, c.bandAlpha);

        // 高德地图小窗（裁一块贴过来，其余元素全丢）
        if (c.showAmap && amapFrame != null && !amapFrame.isRecycled()) {
            int sx = Math.max(0, Math.min(c.amapSrcX, amapFrame.getWidth() - 1));
            int sy = Math.max(0, Math.min(c.amapSrcY, amapFrame.getHeight() - 1));
            int sw = Math.min(c.amapSrcW, amapFrame.getWidth() - sx);
            int sh = Math.min(c.amapSrcH, amapFrame.getHeight() - sy);
            if (sw > 0 && sh > 0) {
                srcRect.set(sx, sy, sx + sw, sy + sh);
                rect.set(c.amapDstX, c.amapDstY, c.amapDstX + sw, c.amapDstY + sh);
                canvas.drawBitmap(amapFrame, srcRect, rect, imgPaint);
            }
        }

        // 每个元素按自己的坐标选裁剪区，这样在编辑页里娜里都能画出来
        if (c.showEta) pc(c, c.etaX, c.etaY, () -> drawEta(c, s));
        if (c.showClock) pc(c, c.clockX, c.clockY, () -> drawClock(c));
        if (c.showFuel) pc(c, c.fuelX1, c.fuelY, () -> drawFuel(c, s));
        if (c.showSpeed) pc(c, c.speedX, c.speedY, () -> drawSpeed(c, s));
        if (c.showLimit) pc(c, c.limitX, c.limitY, () -> drawLimit(c, s));
        if (c.showTurn) pc(c, c.turnX, c.turnY, () -> drawTurnBlock(c, s));
        if (c.showDistBar) pc(c, c.distX1, c.distY, () -> drawDistBar(c, s));
        if (c.showLights) pc(c, c.lightX, c.lightY, () -> drawLights(c, s));

        // 车道箭头：态势感知上方 300..400 × 0..40
        if (c.showLanes && c.showLaneTop) {
            canvas.save();
            canvas.clipRect(c.bandRightX1, 0, c.bandVertX1, 40);
            drawLanes(c, s);
            canvas.restore();
        }

        return bmp;
    }

    /**
     * 按元素坐标选安全裁剪区，防止画到态势感知/ACC 区。
     * 下带 → 任意 x；右竖条 → 任意 y；左区 → 任意 y；落在留空区则不画。
     */
    private void pc(HudConfig c, float x, float y, Runnable r) {
        if (y >= c.bandRightY) {
            canvas.save();
            canvas.clipRect(0, c.bandRightY, W, H);
            r.run();
            canvas.restore();
        } else if (x >= c.bandVertX1) {
            canvas.save();
            canvas.clipRect(c.bandVertX1, c.bandVertY, W, H);
            r.run();
            canvas.restore();
        } else if (x < c.safeRightX) {
            canvas.save();
            canvas.clipRect(0, 0, c.safeRightX, H);
            r.run();
            canvas.restore();
        }
        // else: 落在态势感知/ACC 留空区，不画
    }

    /** 底板：从 y 到屏底的一块不透明区域 */
    private void drawBand(int x1, int y, int x2, int alpha) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor((alpha << 24) | (C_BG & 0xFFFFFF));
        path.reset();
        path.moveTo(x1, y);
        path.lineTo(x2, y);
        path.lineTo(x2, H);
        path.lineTo(x1, H);
        path.close();
        canvas.drawPath(path, fill);
    }

    // ---------------- 车速 ----------------

    private void drawSpeed(HudConfig c, AmapState s) {
        int v = s.speedKmh();
        String t = v < 0 ? "--" : String.valueOf(v);
        numWide.setTextSize(c.speedSize);
        numWide.setColor(C_WHITE);
        numWide.setShadowLayer(7f, 0, 0, 0xCC000000);
        canvas.save();
        canvas.translate(c.speedX, c.speedY);
        canvas.scale(1.18f, 1.0f);   // 横向拉宽，看着不那么“细长”
        canvas.drawText(t, 0, 0, numWide);
        canvas.restore();
        numWide.clearShadowLayer();

        text.setTextSize(c.unitSize);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(C_DIM);
        canvas.drawText("km/h", c.speedX, c.unitY, text);
    }

    private void drawClock(HudConfig c) {
        text.setTextSize(c.clockSize);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(C_WHITE);
        String t = FMT.format(new Date());
        canvas.drawText(t, c.clockX, c.clockY, text);
    }

    // ---------------- 左上 ETA 卡 ----------------

    private void drawEta(HudConfig c, AmapState s) {
        rect.set(c.etaX, c.etaY, c.etaX + c.etaW, c.etaY + c.etaH);
        fill.setColor(0xF00A0D12);
        canvas.drawRoundRect(rect, 8, 8, fill);

        int x = c.etaX + 10;
        int y = c.etaY + 22;
        text.setTextAlign(Paint.Align.LEFT);

        boolean hasNav = s.etaText != null || s.remainDis >= 0 || s.remainTime >= 0;
        int mainColor = hasNav ? C_WHITE : 0xFF5B6673;

        // 第一行：到达时间
        String eta = hasNav ? etaClock(s) : "--:--";
        drawDot(x, y - 5, hasNav ? C_GREEN : 0xFF5B6673);
        num.setTextSize(17);
        num.setTextAlign(Paint.Align.LEFT);
        num.setColor(mainColor);
        canvas.drawText(eta, x + 12, y, num);
        text.setTextSize(11);
        text.setColor(hasNav ? C_DIM : 0xFF5B6673);
        canvas.drawText("到", x + 12 + 44, y, text);

        // 第二行：剩余里程
        y += 26;
        drawDot(x, y - 5, mainColor);
        num.setTextSize(17);
        num.setColor(mainColor);
        canvas.drawText(hasNav ? distText(s.remainDis) : "-- km", x + 12, y, num);

        // 第三行：没导航时显示“已到达”灰字，不让卡片空一块
        y += 26;
        drawDot(x, y - 5, mainColor);
        num.setTextSize(17);
        num.setColor(mainColor);
        canvas.drawText(hasNav ? minText(s.remainTime) : "已到达", x + 12, y, num);
    }

    private String etaClock(AmapState s) {
        if (s.etaText != null) {
            int i = s.etaText.indexOf(':');
            if (i > 0) {
                // 从冒号前两位开始试，其次一位：预计11:43到达 -> 11:43
                int[] starts = new int[]{i - 2, i - 1};
                for (int k : starts) {
                    if (k < 0) continue;
                    int end = Math.min(i + 3, s.etaText.length());
                    String t = s.etaText.substring(k, end);
                    if (t.matches("\\d{1,2}:\\d{2}")) return t;
                }
            }
        }
        if (s.remainTime > 0) {
            long eta = System.currentTimeMillis() + s.remainTime * 1000L;
            return FMT.format(new Date(eta));
        }
        return "--:--";
    }

    private void drawDot(int x, int y, int color) {
        fill.setColor(color);
        canvas.drawCircle(x, y, 3f, fill);
    }

    // ---------------- 限速牌 ----------------

    private void drawLimit(HudConfig c, AmapState s) {
        int v = s.limitKmh();
        fill.setColor(0xE6FFFFFF);
        canvas.drawCircle(c.limitX, c.limitY, c.limitR, fill);

        stroke.setStrokeWidth(4f);
        stroke.setColor(v > 0 ? C_RED : 0x77FF3B30);   // 无数据时也给个淡红环，方便调位置
        canvas.drawCircle(c.limitX, c.limitY, c.limitR - 2, stroke);

        num.setTextAlign(Paint.Align.CENTER);
        num.setTextSize(c.limitR * 1.05f);
        num.setColor(v > 0 ? 0xFF111111 : 0xAA111111);
        String t = v > 0 ? String.valueOf(v) : "--";
        canvas.drawText(t, c.limitX, c.limitY + c.limitR * 0.38f, num);
    }

    // ---------------- 时间/油量条 ----------------

    private void drawFuel(HudConfig c, AmapState s) {
        int pct = s.fuelPercent();
        float liters = s.fuelLiters(c.fuelCapacity);
        // 轨道
        fill.setColor(0x66FFFFFF);
        rect.set(c.fuelX1, c.fuelY - c.fuelH / 2f, c.fuelX2, c.fuelY + c.fuelH / 2f);
        canvas.drawRoundRect(rect, c.fuelH, c.fuelH, fill);

        if (pct >= 0) {
            int p = Math.max(0, Math.min(100, pct));
            float x2 = c.fuelX1 + (c.fuelX2 - c.fuelX1) * p / 100f;
            fill.setColor(p < 15 ? C_RED : C_WHITE);
            rect.set(c.fuelX1, c.fuelY - c.fuelH / 2f, x2, c.fuelY + c.fuelH / 2f);
            canvas.drawRoundRect(rect, c.fuelH, c.fuelH, fill);
        }
        text.setTextSize(c.fuelTextSize);
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(0xFFFFFFFF);
        String label;
        if (pct >= 0) {
            label = pct + "%";
            if (liters >= 0) label += String.format(Locale.US, " %.0fL", liters);
            if (s.dteKm >= 0) label += String.format(Locale.US, "  续%.0fkm", s.dteKm);
        } else {
            label = "油 --";
        }
        canvas.drawText(label, c.fuelX1, c.fuelY - 7, text);

        if (c.showFuelEco) {
            String eco = s.ecoText();
            if (eco.length() > 0) {
                text.setTextSize(Math.max(8, c.fuelTextSize - 2));
                text.setColor(C_DIM);
                canvas.drawText(eco, c.fuelX1, c.fuelY - 7 - c.fuelTextSize - 1, text);
            }
        }
    }

    // ---------------- 右下：转向 + 剩余公里 + 进度条 ----------------

    private void drawTurnBlock(HudConfig c, AmapState s) {
        if (s.segRemainDis < 0 && !s.naviActive) return;   // 没导航时整块不画
        drawTurnArrow(c.turnX, c.turnY, c.turnSize, s.icon);

        num.setTextSize(c.turnDistSize);
        num.setTextAlign(Paint.Align.LEFT);
        num.setColor(C_WHITE);
        canvas.drawText(distText(s.segRemainDis), c.turnDistX, c.turnDistY + c.turnDistSize * 0.35f, num);
    }

    private void drawDistBar(HudConfig c, AmapState s) {
        fill.setColor(0x55FFFFFF);
        rect.set(c.distX1, c.distY - c.distH / 2f, c.distX2, c.distY + c.distH / 2f);
        canvas.drawRoundRect(rect, c.distH, c.distH, fill);

        // 无导航：只留一整条灰线
        if (!s.isNavigating() || s.remainDis < 0 || s.allDis <= 0) return;

        float ratio = Math.max(0f, Math.min(1f, s.remainDis / (float) s.allDis));
        float x = c.distX1 + (c.distX2 - c.distX1) * (1f - ratio);
        fill.setColor(C_GREEN);
        rect.set(x, c.distY - c.distH / 2f, c.distX2, c.distY + c.distH / 2f);
        canvas.drawRoundRect(rect, c.distH, c.distH, fill);

        fill.setColor(C_WHITE);
        canvas.drawCircle(x, c.distY, c.distH + 1.5f, fill);
    }

    /** 高德 ICON：1直 2左 3右 4左前 5右前 6掉头 65到达 */
    private void drawTurnArrow(float cx, float cy, float size, int icon) {
        drawTurnArrow(cx, cy, size, icon, C_WHITE);
    }

    private void drawTurnArrow(float cx, float cy, float size, int icon, int color) {
        float r = size * 0.5f;
        stroke.setStrokeWidth(Math.max(3f, size * 0.16f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(color);
        path.reset();
        float head = Math.max(5f, size * 0.28f);

        switch (icon) {
            case 2: // 左转
                path.moveTo(cx + r, cy + r);
                path.lineTo(cx + r, cy);
                path.lineTo(cx - r + 2, cy);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - r, cy);
                path.lineTo(cx - r + head, cy - head);
                path.lineTo(cx - r + head, cy + head);
                path.close();
                fill.setColor(color);
                canvas.drawPath(path, fill);
                break;
            case 3: // 右转
                path.moveTo(cx - r, cy + r);
                path.lineTo(cx - r, cy);
                path.lineTo(cx + r - 2, cy);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx + r, cy);
                path.lineTo(cx + r - head, cy - head);
                path.lineTo(cx + r - head, cy + head);
                path.close();
                fill.setColor(color);
                canvas.drawPath(path, fill);
                break;
            case 6: // 掉头
                path.moveTo(cx + r * 0.6f, cy + r);
                path.lineTo(cx + r * 0.6f, cy - r * 0.2f);
                path.moveTo(cx + r * 0.6f, cy - r * 0.2f);
                path.lineTo(cx - r * 0.6f, cy - r * 0.2f);
                path.lineTo(cx - r * 0.6f, cy + r);
                canvas.drawPath(path, stroke);
                break;
            case 65: // 到达
                stroke.setStrokeWidth(Math.max(3f, size * 0.14f));
                canvas.drawCircle(cx, cy, r * 0.9f, stroke);
                fill.setColor(color);
                canvas.drawCircle(cx, cy, r * 0.35f, fill);
                break;
            case 4: // 左前
            case 5: // 右前
            default: {
                int sgn = icon == 5 ? 1 : (icon == 4 ? -1 : 0);
                path.moveTo(cx, cy + r);
                if (sgn == 0) {
                    path.lineTo(cx, cy - r);
                } else {
                    path.lineTo(cx + sgn * r * 0.55f, cy - r * 0.55f);
                }
                canvas.drawPath(path, stroke);
                float tipX = sgn == 0 ? cx : cx + sgn * r * 0.55f;
                float tipY = sgn == 0 ? cy - r : cy - r * 0.55f;
                path.reset();
                path.moveTo(tipX, tipY - head * 0.2f);
                path.lineTo(tipX - head, tipY + head);
                path.lineTo(tipX + head, tipY + head);
                path.close();
                fill.setColor(color);
                canvas.drawPath(path, fill);
                break;
            }
        }
    }

    // ---------------- 红绿灯 ----------------

    /**
     * 红绿灯：左转/直行/右转 竖排三行，读秒在各自右侧竖排。
     * 只有一个方向有数据时（导航中）只画那一行，并在中间行。
     */
    private void drawLights(HudConfig c, AmapState s) {
        int[] order = {1, 2, 4};
        boolean nav = s.isNavigating();

        if (nav) {
            // 导航：优先路线方向；该方向没包时退回显示任意一个新鲜方向（避免路口后整块消失）
            int k = s.routeLightDir();
            if (s.lightFresh(k)) {
                drawLightRow(c, s, k, c.lightY + c.lightRowGap);
            } else {
                for (int i = 0; i < order.length; i++) {
                    if (!s.lightFresh(order[i])) continue;
                    drawLightRow(c, s, order[i], c.lightY + c.lightRowGap);
                    break;
                }
            }
        } else {
            // 巡航：前方路口所有方向都显示（左/直/右）
            for (int i = 0; i < order.length; i++) {
                int k = order[i];
                if (!s.lightFresh(k)) continue;
                drawLightRow(c, s, k, c.lightY + i * c.lightRowGap);
            }
        }
    }

    private void drawLightRow(HudConfig c, AmapState s, int k, float y) {
        AmapState.LightState l = s.light(k);
        if (l == null) return;
        int color = colorOf(l.color);
        int live = s.lightLive(k);
        drawRefArrow(c.lightX, y, c.lightSize, lightDirIcon(k), color);
        if (live < 0) return;
        num.setTextAlign(Paint.Align.LEFT);
        num.setColor(color);
        num.setTextSize(c.cdSize);
        canvas.drawText(String.valueOf(live), c.lightX + c.cdDx, y + c.cdSize * 0.36f, num);
    }

    /**
     * 按参考图绘制的箭头：粗杆 + 90° 人字头，方角（MITER），无外圈/无底色。
     * icon：1 直 / 2 左 / 3 右 / 6 掉头
     */
    private void drawRefArrow(float cx, float cy, float s, int icon, int color) {
        float w = Math.max(3f, s * 0.26f);
        float arm = s * 0.28f;
        float tip = s * 0.46f;
        float shaft = s * 0.42f;

        fill.setColor(color);
        stroke.setColor(color);
        stroke.setStrokeWidth(w);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setStrokeJoin(Paint.Join.MITER);

        switch (icon) {
            case 2: { // 左
                float tx = cx - tip;
                path.reset();
                path.moveTo(tx, cy);
                path.lineTo(tx + arm, cy - arm);
                path.moveTo(tx, cy);
                path.lineTo(tx + arm, cy + arm);
                canvas.drawPath(path, stroke);
                rect.set(tx + arm * 0.55f, cy - w / 2f, cx + shaft, cy + w / 2f);
                canvas.drawRect(rect, fill);
                break;
            }
            case 3: { // 右
                float tx = cx + tip;
                path.reset();
                path.moveTo(tx, cy);
                path.lineTo(tx - arm, cy - arm);
                path.moveTo(tx, cy);
                path.lineTo(tx - arm, cy + arm);
                canvas.drawPath(path, stroke);
                rect.set(cx - shaft, cy - w / 2f, tx - arm * 0.55f, cy + w / 2f);
                canvas.drawRect(rect, fill);
                break;
            }
            case 6: { // 掉头
                path.reset();
                path.moveTo(cx + s * 0.24f, cy + s * 0.44f);
                path.lineTo(cx + s * 0.24f, cy - s * 0.06f);
                path.lineTo(cx - s * 0.24f, cy - s * 0.06f);
                path.lineTo(cx - s * 0.24f, cy + s * 0.22f);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - s * 0.24f, cy + s * 0.46f);
                path.lineTo(cx - s * 0.24f - arm, cy + s * 0.46f - arm);
                path.moveTo(cx - s * 0.24f, cy + s * 0.46f);
                path.lineTo(cx - s * 0.24f + arm, cy + s * 0.46f - arm);
                canvas.drawPath(path, stroke);
                break;
            }
            default: { // 直
                float ty = cy - tip;
                path.reset();
                path.moveTo(cx, ty);
                path.lineTo(cx - arm, ty + arm);
                path.moveTo(cx, ty);
                path.lineTo(cx + arm, ty + arm);
                canvas.drawPath(path, stroke);
                rect.set(cx - w / 2f, ty + arm * 0.55f, cx + w / 2f, cy + shaft);
                canvas.drawRect(rect, fill);
                break;
            }
        }
    }

    /**
     * 国标风格箭头：短杆 + 长斜线箭头。
     * 直行：竖杆稍短、两斜线拉长；左右转：纯 90° 水平箭头，不带下方竖线。
     * icon 用高德语义：1 直 / 2 左 / 3 右 / 6 掉头
     */
    private void drawChevron(float cx, float cy, float size, int icon, int color, float width) {
        float s = size;
        stroke.setStrokeWidth(width);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(color);
        path.reset();
        switch (icon) {
            case 2:   // 左转
                path.moveTo(cx + s * 0.42f, cy);
                path.lineTo(cx + s * 0.02f, cy);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx + s * 0.18f, cy - s * 0.30f);
                path.lineTo(cx - s * 0.50f, cy);
                path.lineTo(cx + s * 0.18f, cy + s * 0.30f);
                canvas.drawPath(path, stroke);
                break;
            case 3:   // 右转
                path.moveTo(cx - s * 0.42f, cy);
                path.lineTo(cx - s * 0.02f, cy);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - s * 0.18f, cy - s * 0.30f);
                path.lineTo(cx + s * 0.50f, cy);
                path.lineTo(cx - s * 0.18f, cy + s * 0.30f);
                canvas.drawPath(path, stroke);
                break;
            case 6:   // 掉头
                path.moveTo(cx + s * 0.30f, cy + s * 0.42f);
                path.lineTo(cx + s * 0.30f, cy - s * 0.05f);
                path.lineTo(cx - s * 0.30f, cy - s * 0.05f);
                path.lineTo(cx - s * 0.30f, cy + s * 0.22f);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - s * 0.30f - s * 0.22f, cy + s * 0.20f);
                path.lineTo(cx - s * 0.30f, cy + s * 0.50f);
                path.lineTo(cx - s * 0.30f + s * 0.22f, cy + s * 0.20f);
                canvas.drawPath(path, stroke);
                break;
            default:  // 直行：短杆 + 长斜线
                path.moveTo(cx, cy + s * 0.42f);
                path.lineTo(cx, cy - s * 0.02f);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - s * 0.30f, cy - s * 0.16f);
                path.lineTo(cx, cy - s * 0.50f);
                path.lineTo(cx + s * 0.30f, cy - s * 0.16f);
                canvas.drawPath(path, stroke);
                break;
        }
    }

    /** 简洁实心箭头，无外圈无底色（参考原车红绿灯） */
    private void drawLightArrow(float cx, float cy, float size, int dir, int color) {
        float r = size * 0.5f;
        float shaft = Math.max(3.5f, size * 0.30f);
        float head = size * 0.52f;
        fill.setColor(color);
        stroke.setColor(color);
        stroke.setStrokeWidth(shaft);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        switch (dir) {
            case 1: { // 左转
                path.reset();
                path.moveTo(cx + r * 0.5f, cy + r);
                path.lineTo(cx + r * 0.5f, cy - r * 0.45f);
                path.lineTo(cx - r * 0.1f, cy - r * 0.45f);
                canvas.drawPath(path, stroke);
                triLeft(cx - r * 0.95f, cy - r * 0.45f, head);
                break;
            }
            case 4: { // 右转
                path.reset();
                path.moveTo(cx - r * 0.5f, cy + r);
                path.lineTo(cx - r * 0.5f, cy - r * 0.45f);
                path.lineTo(cx + r * 0.1f, cy - r * 0.45f);
                canvas.drawPath(path, stroke);
                triRight(cx + r * 0.95f, cy - r * 0.45f, head);
                break;
            }
            case 3: { // 掉头
                path.reset();
                path.moveTo(cx + r * 0.55f, cy + r);
                path.lineTo(cx + r * 0.55f, cy - r * 0.15f);
                path.lineTo(cx - r * 0.45f, cy - r * 0.15f);
                path.lineTo(cx - r * 0.45f, cy + r);
                canvas.drawPath(path, stroke);
                triDown(cx - r * 0.45f, cy + r * 0.95f, head);
                break;
            }
            default: { // 直行
                path.reset();
                path.moveTo(cx, cy + r);
                path.lineTo(cx, cy - r * 0.35f);
                canvas.drawPath(path, stroke);
                triUp(cx, cy - r, head);
                break;
            }
        }
    }

    private void triUp(float x, float y, float h) {
        path.reset();
        path.moveTo(x, y);
        path.lineTo(x - h * 0.55f, y + h);
        path.lineTo(x + h * 0.55f, y + h);
        path.close();
        canvas.drawPath(path, fill);
    }

    private void triDown(float x, float y, float h) {
        path.reset();
        path.moveTo(x, y);
        path.lineTo(x - h * 0.55f, y - h);
        path.lineTo(x + h * 0.55f, y - h);
        path.close();
        canvas.drawPath(path, fill);
    }

    private void triLeft(float x, float y, float h) {
        path.reset();
        path.moveTo(x, y);
        path.lineTo(x + h, y - h * 0.55f);
        path.lineTo(x + h, y + h * 0.55f);
        path.close();
        canvas.drawPath(path, fill);
    }

    private void triRight(float x, float y, float h) {
        path.reset();
        path.moveTo(x, y);
        path.lineTo(x - h, y - h * 0.55f);
        path.lineTo(x - h, y + h * 0.55f);
        path.close();
        canvas.drawPath(path, fill);
    }

    private int colorOf(int lightColor) {
        switch (lightColor) {
            case 1: return C_RED;
            case 4: return C_GREEN;
            case 2:
            case 3: return C_YELLOW;
            default: return C_DIM;
        }
    }

    /** 灯的方向字节 -> 转向图：1左 2直 3掉头 4右 */
    private int lightDirIcon(int dir) {
        switch (dir) {
            case 1: return 2;
            case 2: return 1;
            case 3: return 6;
            case 4: return 3;
            default: return 1;
        }
    }

    // ---------------- 车道箭头（态势感知上方，白箭头） ----------------

    private void drawLanes(HudConfig c, AmapState s) {
        if (!s.laneValid || s.laneIcons.length == 0) return;
        int n = Math.min(s.laneIcons.length, 5);
        float h = c.laneSize;
        float cell = Math.min(24f, h * 0.8f);     // 单个箭头格宽
        float w = cell * 0.72f;
        float gap = (c.laneSize > 0 ? 3f : 3f);
        float totalW = n * w + (n - 1) * gap;
        float x0 = c.laneX - totalW / 2f;
        float top = c.laneY;

        fill.setColor(0xFF07090C);
        rect.set(x0 - 4, top - 2, x0 + totalW + 4, top + h + 4);
        canvas.drawRoundRect(rect, 5, 5, fill);

        for (int i = 0; i < n; i++) {
            float cx = x0 + i * (w + gap) + w / 2f;
            boolean advised = s.laneAdvised[i];
            int col = advised ? 0xFFFFFFFF : 0xFF8A94A0;
            drawRefArrow(cx, top + h * 0.5f, h, laneIconToDir(s.laneIcons[i]), col);
        }

        // 车道分隔线，看起来像“车道划分”
        stroke.setStrokeWidth(1f);
        stroke.setColor(0x44FFFFFF);
        for (int i = 0; i <= n; i++) {
            float lx = x0 + i * (w + gap) - gap / 2f;
            canvas.drawLine(lx, top + h * 0.18f, lx, top + h * 0.86f, stroke);
        }
    }

    /**
     * 高德车道图集 id → 箭头方向（粗映射，后续可用实际图标校准）：
     * 0-2 直行 / 3-8 左转 / 9-14 右转 / ≥15 推荐车道按直行，含 32 视为右转
     */
    private int laneIconToDir(int id) {
        if (id >= 24 && id <= 31) return 3;   // 右
        if (id >= 32 && id <= 39) return 3;
        if (id >= 16 && id <= 23) return 2;   // 左
        return 1;                              // 直
    }

    // ---------------- 格式化 ----------------

    public static String distText(int m) {
        if (m < 0) return "--";
        if (m < 1000) return m + " m";
        return String.format(Locale.US, "%.1f km", m / 1000.0);
    }

    public static String minText(int sec) {
        if (sec < 0) return "--";
        int min = Math.round(sec / 60f);
        if (min < 60) return min + " min";
        return (min / 60) + " h " + (min % 60) + " min";
    }
}
