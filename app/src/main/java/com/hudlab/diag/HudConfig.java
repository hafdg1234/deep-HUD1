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

    public int bandY = 118;
    public int bandAlpha = 205;

    public int speedX = 240, speedY = 190, speedSize = 62;
    public int unitX = 240, unitY = 220, unitSize = 13;
    public int clockX = 78, clockY = 186, clockSize = 24;

    public int fuelX1 = 30, fuelX2 = 178, fuelY = 214, fuelH = 5;

    public int limitX = 322, limitY = 190, limitR = 21;

    public int etaX = 10, etaY = 24, etaW = 150, etaH = 76;

    public int turnX = 356, turnY = 150, turnSize = 24;
    public int turnDistX = 404, turnDistY = 152, turnDistSize = 18;

    public int distX1 = 348, distX2 = 472, distY = 212, distH = 5;

    public int lightX = 240, lightY = 26, lightSize = 18, lightGap = 8;

    public boolean showSpeed = true;
    public boolean showClock = true;
    public boolean showFuel = true;
    public boolean showLimit = true;
    public boolean showEta = true;
    public boolean showTurn = true;
    public boolean showDistBar = true;
    public boolean showLights = true;
    public boolean showLanes = false;

    public int laneX = 400, laneY = 60, laneSize = 26;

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
            c.bandY = o.optInt("bandY", c.bandY);
            c.bandAlpha = o.optInt("bandAlpha", c.bandAlpha);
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
            o.put("bandY", bandY);
            o.put("bandAlpha", bandAlpha);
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
