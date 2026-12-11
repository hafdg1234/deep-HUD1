package com.hudlab.diag;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/**
 * 布局配置：从 /sdcard/Android/data/com.hudlab.diag/files/layout.json 读，
 * 不存在则写一份默认的出来。这样调坐标不用重新打包，adb push 后点"重载布局"即可。
 */
public class HudConfig {

    /** 布局版本：默认值改了就要 +1，旧文件会自动被覆盖 */
    public static final int CFG_VERSION = 11;

    // 左区：x < safeRightX（避开态势感知 300..400）
    public int safeRightX = 300;

    public int bandY = 0;
    public int bandX2 = 300;
    public int bandAlpha = 255;

    // 右区底带：态势感知下方 300..480 × 201..240
    public boolean showRightStrip = true;
    public int bandRightX1 = 300;
    public int bandRightX2 = 480;
    public int bandRightY = 201;

    // 右竖条：ACC 限速下方 400..480 × 100..240（放限速牌与红绿灯）
    public int bandVertX1 = 400;
    public int bandVertY = 100;

    // 车道箭头：态势感知上方 300..400 × 0..40
    public boolean showLaneTop = true;

    public int speedX = 237, speedY = 194, speedSize = 40;
    public int unitX = 237, unitY = 231, unitSize = 12;
    public int clockX = 46, clockY = 196, clockSize = 22;

    public int fuelX1 = 16, fuelX2 = 191, fuelY = 235, fuelH = 5;
    /** 油箱容积（升），用于把 PPS 的 Fuel 换算成百分比；大狗 1.5T/2.0T 均按 57L 起 */
    public int fuelCapacity = 57;
    /** 油量文字字号 */
    public int fuelTextSize = 12;
    /** 是否显示瞬时油耗行（行驶 L/100km，驻车 L/h） */
    public boolean showFuelEco = true;

    // 限速牌回到车速右侧（左区）
    public int limitX = 301, limitY = 213, limitR = 15;

    public int etaX = 6, etaY = 22, etaW = 146, etaH = 78;

    // 转向与剩余里程放在态势感知下方的底带
    public int turnX = 394, turnY = 209, turnSize = 20;
    public int turnDistX = 414, turnDistY = 216, turnDistSize = 16;

    public int distX1 = 278, distX2 = 472, distY = 233, distH = 5;

    public int lightX = 414, lightY = 120, lightSize = 24, lightGap = 8;
    public int lightRowGap = 34;
    public int cdX = 452, cdY = 120, cdSize = 20, cdGap = 18;
    /** 读秒相对灯中心的横向偏移 */
    public int cdDx = 20;

    public boolean showSpeed = true;
    public boolean showClock = true;
    public boolean showFuel = true;
    public boolean showLimit = true;
    public boolean showEta = true;
    public boolean showTurn = true;
    public boolean showDistBar = true;
    public boolean showLights = true;
    public boolean showLanes = true;

    public int laneX = 350, laneY = 6, laneSize = 26;

    // ---- 高德地图小窗（从它推的整图里裁剪一块贴过来）----
    public boolean showAmap = false;
    public int amapSrcX = 0, amapSrcY = 0, amapSrcW = 480, amapSrcH = 240;
    public int amapDstX = 0, amapDstY = 0;

    /** 红绿灯读秒倍率（某些路口高德给的值是实际秒×2，设 0.5 校正） */
    public float lightCdScale = 1f;

    public static File file(Context ctx) {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, "layout.json");
    }

    public static HudConfig load(Context ctx) {
        HudConfig c = new HudConfig();
        File f = file(ctx);
        try {
            if (!f.exists()) {
                c.save(ctx);
                XLog.line("layout.json 不存在，已写入默认值: " + f.getAbsolutePath());
                return c;
            }
            byte[] b = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            int n = in.read(b);
            in.close();
            JSONObject o = new JSONObject(new String(b, 0, n, "UTF-8"));
            int ver = o.optInt("cfgVersion", 0);
            if (ver < CFG_VERSION) {
                XLog.line("layout.json 版本 " + ver + " < " + CFG_VERSION + "，已用新默认值覆盖");
                c.save(ctx);
                return c;
            }
            c.bandY = o.optInt("bandY", c.bandY);
            c.bandX2 = o.optInt("bandX2", c.bandX2);
            c.bandAlpha = o.optInt("bandAlpha", c.bandAlpha);
            c.safeRightX = o.optInt("safeRightX", c.safeRightX);
            c.showRightStrip = o.optBoolean("showRightStrip", c.showRightStrip);
            c.bandRightX1 = o.optInt("bandRightX1", c.bandRightX1);
            c.bandRightX2 = o.optInt("bandRightX2", c.bandRightX2);
            c.bandRightY = o.optInt("bandRightY", c.bandRightY);
            c.bandVertX1 = o.optInt("bandVertX1", c.bandVertX1);
            c.bandVertY = o.optInt("bandVertY", c.bandVertY);
            c.showLaneTop = o.optBoolean("showLaneTop", c.showLaneTop);
            c.cdX = o.optInt("cdX", c.cdX);
            c.cdY = o.optInt("cdY", c.cdY);
            c.cdSize = o.optInt("cdSize", c.cdSize);
            c.cdGap = o.optInt("cdGap", c.cdGap);
            c.lightRowGap = o.optInt("lightRowGap", c.lightRowGap);
            c.cdDx = o.optInt("cdDx", c.cdDx);
            c.speedX = o.optInt("speedX", c.speedX);
            c.speedY = o.optInt("speedY", c.speedY);
            c.speedSize = o.optInt("speedSize", c.speedSize);
            c.unitY = o.optInt("unitY", c.unitY);
            c.clockX = o.optInt("clockX", c.clockX);
            c.clockY = o.optInt("clockY", c.clockY);
            c.clockSize = o.optInt("clockSize", c.clockSize);
            c.fuelX1 = o.optInt("fuelX1", c.fuelX1);
            c.fuelX2 = o.optInt("fuelX2", c.fuelX2);
            c.fuelY = o.optInt("fuelY", c.fuelY);
            c.fuelCapacity = o.optInt("fuelCapacity", c.fuelCapacity);
            c.fuelTextSize = o.optInt("fuelTextSize", c.fuelTextSize);
            c.showFuelEco = o.optBoolean("showFuelEco", c.showFuelEco);
            c.limitX = o.optInt("limitX", c.limitX);
            c.limitY = o.optInt("limitY", c.limitY);
            c.limitR = o.optInt("limitR", c.limitR);
            c.etaX = o.optInt("etaX", c.etaX);
            c.etaY = o.optInt("etaY", c.etaY);
            c.etaW = o.optInt("etaW", c.etaW);
            c.etaH = o.optInt("etaH", c.etaH);
            c.turnX = o.optInt("turnX", c.turnX);
            c.turnY = o.optInt("turnY", c.turnY);
            c.turnSize = o.optInt("turnSize", c.turnSize);
            c.turnDistX = o.optInt("turnDistX", c.turnDistX);
            c.turnDistY = o.optInt("turnDistY", c.turnDistY);
            c.turnDistSize = o.optInt("turnDistSize", c.turnDistSize);
            c.distX1 = o.optInt("distX1", c.distX1);
            c.distX2 = o.optInt("distX2", c.distX2);
            c.distY = o.optInt("distY", c.distY);
            c.lightX = o.optInt("lightX", c.lightX);
            c.lightY = o.optInt("lightY", c.lightY);
            c.lightSize = o.optInt("lightSize", c.lightSize);
            c.lightGap = o.optInt("lightGap", c.lightGap);
            c.laneX = o.optInt("laneX", c.laneX);
            c.laneY = o.optInt("laneY", c.laneY);
            c.laneSize = o.optInt("laneSize", c.laneSize);
            c.showAmap = o.optBoolean("showAmap", c.showAmap);
            c.amapSrcX = o.optInt("amapSrcX", c.amapSrcX);
            c.amapSrcY = o.optInt("amapSrcY", c.amapSrcY);
            c.amapSrcW = o.optInt("amapSrcW", c.amapSrcW);
            c.amapSrcH = o.optInt("amapSrcH", c.amapSrcH);
            c.amapDstX = o.optInt("amapDstX", c.amapDstX);
            c.amapDstY = o.optInt("amapDstY", c.amapDstY);
            c.lightCdScale = (float) o.optDouble("lightCdScale", c.lightCdScale);
            c.showSpeed = o.optBoolean("showSpeed", c.showSpeed);
            c.showClock = o.optBoolean("showClock", c.showClock);
            c.showFuel = o.optBoolean("showFuel", c.showFuel);
            c.showLimit = o.optBoolean("showLimit", c.showLimit);
            c.showEta = o.optBoolean("showEta", c.showEta);
            c.showTurn = o.optBoolean("showTurn", c.showTurn);
            c.showDistBar = o.optBoolean("showDistBar", c.showDistBar);
            c.showLights = o.optBoolean("showLights", c.showLights);
            c.showLanes = o.optBoolean("showLanes", c.showLanes);
            XLog.line("layout.json 已加载: " + f.getAbsolutePath());
        } catch (Throwable t) {
            XLog.line("layout.json 读取失败，用默认值: " + t);
        }
        return c;
    }

    public void save(Context ctx) {
        try {
            JSONObject o = new JSONObject();
            o.put("cfgVersion", CFG_VERSION);
            o.put("bandY", bandY);
            o.put("bandX2", bandX2);
            o.put("bandAlpha", bandAlpha);
            o.put("safeRightX", safeRightX);
            o.put("showRightStrip", showRightStrip);
            o.put("bandRightX1", bandRightX1);
            o.put("bandRightX2", bandRightX2);
            o.put("bandRightY", bandRightY);
            o.put("bandVertX1", bandVertX1);
            o.put("bandVertY", bandVertY);
            o.put("showLaneTop", showLaneTop);
            o.put("cdX", cdX);
            o.put("cdY", cdY);
            o.put("cdSize", cdSize);
            o.put("cdGap", cdGap);
            o.put("lightRowGap", lightRowGap);
            o.put("cdDx", cdDx);
            o.put("speedX", speedX);
            o.put("speedY", speedY);
            o.put("speedSize", speedSize);
            o.put("unitY", unitY);
            o.put("clockX", clockX);
            o.put("clockY", clockY);
            o.put("clockSize", clockSize);
            o.put("fuelX1", fuelX1);
            o.put("fuelX2", fuelX2);
            o.put("fuelY", fuelY);
            o.put("fuelCapacity", fuelCapacity);
            o.put("fuelTextSize", fuelTextSize);
            o.put("showFuelEco", showFuelEco);
            o.put("limitX", limitX);
            o.put("limitY", limitY);
            o.put("limitR", limitR);
            o.put("etaX", etaX);
            o.put("etaY", etaY);
            o.put("etaW", etaW);
            o.put("etaH", etaH);
            o.put("turnX", turnX);
            o.put("turnY", turnY);
            o.put("turnSize", turnSize);
            o.put("turnDistX", turnDistX);
            o.put("turnDistY", turnDistY);
            o.put("turnDistSize", turnDistSize);
            o.put("distX1", distX1);
            o.put("distX2", distX2);
            o.put("distY", distY);
            o.put("lightX", lightX);
            o.put("lightY", lightY);
            o.put("lightSize", lightSize);
            o.put("lightGap", lightGap);
            o.put("laneX", laneX);
            o.put("laneY", laneY);
            o.put("laneSize", laneSize);
            o.put("showAmap", showAmap);
            o.put("amapSrcX", amapSrcX);
            o.put("amapSrcY", amapSrcY);
            o.put("amapSrcW", amapSrcW);
            o.put("amapSrcH", amapSrcH);
            o.put("amapDstX", amapDstX);
            o.put("amapDstY", amapDstY);
            o.put("lightCdScale", lightCdScale);
            o.put("showSpeed", showSpeed);
            o.put("showClock", showClock);
            o.put("showFuel", showFuel);
            o.put("showLimit", showLimit);
            o.put("showEta", showEta);
            o.put("showTurn", showTurn);
            o.put("showDistBar", showDistBar);
            o.put("showLights", showLights);
            o.put("showLanes", showLanes);
            File f = file(ctx);
            FileOutputStream out = new FileOutputStream(f);
            out.write(o.toString(2).getBytes("UTF-8"));
            out.close();
        } catch (Throwable t) {
            XLog.line("layout.json 写入失败: " + t);
        }
    }
}
