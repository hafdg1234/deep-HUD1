package com.hudlab.diag;

import android.content.Intent;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

/** 把高德广播解析成 HUD 需要的状态 */
public class AmapState {

    // 导航
    public volatile boolean naviActive = false;
    public volatile long last10001 = 0;
    public volatile int remainDis = -1;
    public volatile int remainTime = -1;
    public volatile int allDis = -1;
    public volatile int allTime = -1;
    public volatile int segRemainDis = -1;
    public volatile int segRemainTime = -1;
    public volatile String curRoad = null;
    public volatile String nextRoad = null;
    public volatile int icon = -1;
    public volatile int nextIcon = -1;
    public volatile int limitedSpeed = -1;
    public volatile int curSpeed = -1;
    public volatile String etaText = null;
    public volatile int trafficLightNum = -1;
    public volatile int naviState = -1;

    // 红绿灯：按方向分别存（1 左 / 2 直 / 3 掉头 / 4 右）
    public static class LightState {
        public volatile int color = -1;   // 1红 2/3黄 4绿
        public volatile int cd = -1;
        public volatile long ts = 0;
    }

    private final java.util.Map<Integer, LightState> lights =
            new java.util.concurrent.ConcurrentHashMap<Integer, LightState>();

    /** 把高德的方向字节归一到 1左 / 2直 / 3掉头 / 4右 */
    public static int dirKey(int raw) {
        if (raw == 1) return 1;
        if (raw == 3) return 3;
        if (raw == 4) return 4;
        return 2;
    }

    public LightState light(int key) {
        return lights.get(key);
    }

    /** 该方向的灯是否还新鲜（4s 内有包；实测灯色切换有 2~3s 空窗） */
    public boolean lightFresh(int key) {
        LightState l = lights.get(key);
        return l != null && System.currentTimeMillis() - l.ts <= 4000;
    }

    public int lightCount(int[] keys) {
        int n = 0;
        for (int k : keys) if (lightFresh(k)) n++;
        return n;
    }

    public void putLight(int dirRaw, int color, int cd) {
        int k = dirKey(dirRaw);
        LightState l = lights.get(k);
        if (l == null) {
            l = new LightState();
            lights.put(k, l);
        }
        l.color = color;
        l.cd = cd;
        l.ts = System.currentTimeMillis();
    }

    public void touchLight(int dirRaw) {
        int k = dirKey(dirRaw);
        LightState l = lights.get(k);
        if (l != null) l.ts = System.currentTimeMillis();
    }

    public void clearLights() {
        lights.clear();
    }

    public String lightSummary() {
        StringBuilder sb = new StringBuilder();
        int[] order = {1, 2, 4};
        for (int k : order) {
            LightState l = lights.get(k);
            if (l == null) continue;
            boolean fresh = System.currentTimeMillis() - l.ts <= 4000;
            sb.append(k).append(':').append(l.color).append('/').append(l.cd)
                    .append(fresh ? "" : "?").append(' ');
        }
        return sb.toString().trim();
    }

    // 车道
    public volatile boolean laneValid = false;
    public volatile int[] laneIcons = new int[0];
    public volatile boolean[] laneAdvised = new boolean[0];
    public volatile long laneTs = 0;

    // 定位
    public volatile double bearing = -1;
    public volatile double gpsSpeed = -1;
    private volatile long gpsTs = 0;

    // ---- 车辆信号（QNX PPS /pps/dynamicData）----
    public volatile float fuelL = -1;          // 油量（升）
    public volatile float dteKm = -1;          // 续航（km）
    public volatile float ifeLH = -1;          // 瞬时油耗（L/h）
    public volatile int vSpeedLimit = -1;      // 电子眼限速
    public volatile float vSpeed = -1;         // 表速
    public volatile int vGear = -1;
    public volatile float vCoolant = -1;
    public volatile int vOdometer = -1;
    private volatile long vSpeedTs = 0;
    private volatile long ppsTs = 0;
    public volatile int ppsCount = 0;

    /** 灯读秒倍率：实测部分路口 field 是实际秒×2，可调 0.5 校正 */
    public volatile float lightCdScale = 1f;
    /** 灯诊断：收到包数 / 最近一包时间 */
    public volatile int lightPackets = 0;
    public volatile long lightLastMs = 0;

    public boolean ppsFresh() {
        return System.currentTimeMillis() - ppsTs < 5000;
    }

    public long ppsAge() {
        return ppsTs == 0 ? -1 : System.currentTimeMillis() - ppsTs;
    }

    /** 解析一行 PPS 属性：KEY:type:value */
    public void applyPps(String key, String value) {
        ppsTs = System.currentTimeMillis();
        ppsCount++;
        try {
            switch (key) {
                case "Fuel": fuelL = Float.parseFloat(value); break;
                case "DTE": dteKm = Float.parseFloat(value); break;
                case "IFE": ifeLH = Float.parseFloat(value); break;
                case "BiasedVehicleSpeedkm":
                    vSpeed = Float.parseFloat(value);
                    vSpeedTs = System.currentTimeMillis();
                    break;
                case "TBTElectronicEyeSpeedLimit":
                    vSpeedLimit = (int) Float.parseFloat(value);
                    break;
                case "GearShiftIndication": vGear = (int) Float.parseFloat(value); break;
                case "CoolantTemperature": vCoolant = Float.parseFloat(value); break;
                case "Odometer": vOdometer = (int) Float.parseFloat(value); break;
                default: break;
            }
        } catch (Throwable ignored) {}
    }

    /** 车速：强制 PPS 表速；丢信号时短时用高德；GPS 弃用 */
    public int speedKmh() {
        if (vSpeed >= 0 && System.currentTimeMillis() - vSpeedTs < 3000) {
            return (int) Math.round(vSpeed);
        }
        if (curSpeed >= 0 && System.currentTimeMillis() - last10001 < 6000) return curSpeed;
        return -1;
    }

    public String speedSource() {
        if (vSpeed >= 0 && System.currentTimeMillis() - vSpeedTs < 3000) return "PPS";
        if (curSpeed >= 0 && System.currentTimeMillis() - last10001 < 6000) return "高德";
        return "无";
    }

    /** 有效限速：高德优先，其次 PPS 的电子眼限速 */
    public int limitKmh() {
        if (limitedSpeed > 0) return limitedSpeed;
        if (vSpeedLimit > 0) return vSpeedLimit;
        return -1;
    }

    /** 是否在导航（10001 有包且确实有路线距离） */
    public boolean isNavigating() {
        return System.currentTimeMillis() - last10001 < 6000 && (remainDis > 0 || segRemainDis > 0);
    }

    /** 导航时应看的灯方向：1 左 / 2 直 / 4 右（由 ICON 推导） */
    public int routeLightDir() {
        if (icon == 2) return 1;
        if (icon == 3) return 4;
        return 2;
    }

    /** 瞬时油耗文本：车自己就是“行驶 L/100km、驻车 L/h”，直接透传 */
    public String ecoText() {
        if (ifeLH < 0) return "";
        int spd = speedKmh();
        if (spd >= 3) {
            return String.format(java.util.Locale.US, "%.1fL/100km", ifeLH);
        }
        return String.format(java.util.Locale.US, "%.1fL/h", ifeLH);
    }

    /** Fuel 字段实测是百分比（加油后 100，低油 9.2），不是升 */
    public int fuelPercent() {
        if (fuelL < 0) return -1;
        return (int) Math.round(Math.max(0f, Math.min(100f, fuelL)));
    }

    public float fuelLiters(int capacity) {
        int p = fuelPercent();
        if (p < 0) return -1;
        return capacity * p / 100f;
    }

    public void onGps(double speedMs) {
        if (speedMs < 0) return;
        gpsSpeed = speedMs * 3.6;
        gpsTs = System.currentTimeMillis();
    }

    public void onAmapSpeed(int kmh) {
        curSpeed = kmh;
    }

    /**
     * 灯的剩余秒。实测 60073 是 1Hz、读秒每秒精确 -1，
     * 所以不能做本地衰减（否则会出现“双倍/掉得快”）。
     */
    public int lightLive(int key) {
        LightState l = lights.get(key);
        if (l == null) return -1;
        if (System.currentTimeMillis() - l.ts > 4000) return -1;
        return l.cd >= 0 ? l.cd : -1;
    }

    // ---------------- 解析 ----------------

    public void onIntent(Intent it) {
        String action = it.getAction();
        if (action == null) return;
        if (action.contains("CRUISE_TRAFFIC_LIGHTS")) {
            parseCruiseLights(it);
            return;
        }
        int kt = intOf(it, "KEY_TYPE", -1);
        switch (kt) {
            case 10001: parse10001(it); break;
            case 60073: parse60073(it); break;
            case 13012: parse13012(it); break;
            case 10019: naviState = intOf(it, "EXTRA_STATE", naviState); break;
            case 10065: parse10065(it); break;
            default: break;
        }
    }

    private void parse10001(Intent it) {
        last10001 = System.currentTimeMillis();
        remainDis = intOf(it, "ROUTE_REMAIN_DIS", remainDis);
        remainTime = intOf(it, "ROUTE_REMAIN_TIME", remainTime);
        allDis = intOf(it, "ROUTE_ALL_DIS", allDis);
        allTime = intOf(it, "ROUTE_ALL_TIME", allTime);
        segRemainDis = intOf(it, "NEXT_SEG_REMAIN_DIS", segRemainDis);
        segRemainTime = intOf(it, "NEXT_SEG_REMAIN_TIME", segRemainTime);
        limitedSpeed = intOf(it, "LIMITED_SPEED", limitedSpeed);
        curRoad = strOf(it, "CUR_ROAD_NAME", curRoad);
        nextRoad = strOf(it, "NEXT_ROAD_NAME", nextRoad);
        icon = intOf(it, "ICON", icon);
        nextIcon = intOf(it, "NEXT_NEXT_TURN_ICON", nextIcon);
        etaText = strOf(it, "ETA_TEXT", etaText);
        trafficLightNum = intOf(it, "routeRemainTrafficLightNum", trafficLightNum);
        int sp = intOf(it, "CUR_SPEED", -1);
        if (sp >= 0) onAmapSpeed(sp);
        naviActive = remainDis > 0 || (segRemainDis > 0);
    }

    private void parse60073(Intent it) {
        int st = intOf(it, "trafficLightStatus", -100);
        int d = intOf(it, "dir", -1);
        int cd = intOf(it, "redLightCountDownSeconds", -1);
        if (st == -100) return;
        lightPackets++;
        lightLastMs = System.currentTimeMillis();

        // waitRound>0 是更远的路口，混进来会“颜色跳变/读秒乱”
        int waitRound = intOf(it, "waitRound", 0);
        if (waitRound > 0) return;

        if (st < 0) {
            // 灯色切换中间有 1~3 秒 st=-1 的过渡段：只刷新时间戳，保留上一次颜色
            touchLight(d);
            return;
        }
        if (cd >= 0) cd = Math.round(cd * lightCdScale);
        putLight(d, st, cd);
    }

    private void parseCruiseLights(Intent it) {
        try {
            Bundle b = it.getExtras();
            if (b == null) return;
            Object o = b.get("data");
            String js = null;
            if (o instanceof String) js = (String) o;
            else if (o instanceof byte[]) js = new String((byte[]) o, "UTF-8");
            if (js == null) return;
            JSONObject root = new JSONObject(js);
            if (root.optInt("clear", 0) == 1) { clearLights(); return; }
            JSONArray arr = root.optJSONArray("lights");
            if (arr == null || arr.length() == 0) { clearLights(); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject l = arr.getJSONObject(i);
                int st = l.optInt("status", -1);
                int dir = l.optInt("direction", -1);
                int cd = l.optInt("countdown", -1);
                if (dir == 8) dir = 3;
                if (st > 0) putLight(dir, st, cd);
            }
        } catch (Throwable t) {
            XLog.line("解析巡航灯失败: " + t);
        }
    }

    private volatile String lastLaneSig = "";

    private void parse13012(Intent it) {
        try {
            Object o = it.getExtras() == null ? null : it.getExtras().get("EXTRA_DRIVE_WAY");
            if (o == null) o = it.getExtras() == null ? null : it.getExtras().get("driveWay");
            String js = null;
            if (o instanceof String) js = (String) o;
            else if (o instanceof byte[]) js = new String((byte[]) o, "UTF-8");
            if (js == null) return;
            JSONObject root = new JSONObject(js);
            if (!root.optBoolean("drive_way_enabled", false)) {
                laneValid = false;
                laneIcons = new int[0];
                laneAdvised = new boolean[0];
                return;
            }
            JSONArray info = root.optJSONArray("drive_way_info");
            if (info == null || info.length() == 0) {
                laneValid = false;
                return;
            }
            int n = Math.min(info.length(), 10);
            int[] icons = new int[n];
            boolean[] adv = new boolean[n];
            for (int i = 0; i < n; i++) {
                JSONObject l = info.getJSONObject(i);
                String s = String.valueOf(l.opt("drive_way_lane_Back_icon"));
                int id = 0;
                try { id = Integer.parseInt(s.trim()); } catch (Throwable ignored) {}
                icons[i] = id;
                adv[i] = id >= 15 && id < 48;   // 图集规则：≥15 为推荐
                if (l.optBoolean("trafficLaneAdvised", false)) adv[i] = true;
            }
            laneIcons = icons;
            laneAdvised = adv;
            laneValid = true;
            laneTs = System.currentTimeMillis();

            // 车道一变就记一行，方便校准 icon→形状映射（不用开广播 dump）
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < n; i++) {
                if (i > 0) sb.append(',');
                sb.append(icons[i]);
                if (adv[i]) sb.append('*');
            }
            String sig = sb.toString();
            if (!sig.equals(lastLaneSig)) {
                lastLaneSig = sig;
                XLog.line("车道变更 " + sig);
            }
        } catch (Throwable t) {
            XLog.line("解析车道失败: " + t);
        }
    }

    private void parse10065(Intent it) {
        try {
            Object o = it.getExtras() == null ? null : it.getExtras().get("EXTRA_LOCATION_INFO");
            String js = null;
            if (o instanceof String) js = (String) o;
            if (js == null) return;
            JSONObject j = new JSONObject(js);
            if (j.has("bearing")) bearing = j.optDouble("bearing", bearing);
            // speed 是高德取的 GPS 速度，已有 LocationManager 的 1Hz 值，不用它；
            // 经纬度高德不广播（CAR_LATITUDE=0），地图定位仍用 Android GPS。
        } catch (Throwable ignored) {}
    }

    // ---------------- 工具 ----------------

    public static int intOf(Intent it, String key, int def) {
        try {
            Bundle b = it.getExtras();
            if (b == null || !b.containsKey(key)) return def;
            Object o = b.get(key);
            if (o instanceof Integer) return (Integer) o;
            if (o instanceof Long) return (int) (long) (Long) o;
            if (o instanceof Short) return (Short) o;
            if (o instanceof String) return Integer.parseInt(((String) o).trim());
            return def;
        } catch (Throwable t) {
            return def;
        }
    }

    public static String strOf(Intent it, String key, String def) {
        try {
            Bundle b = it.getExtras();
            if (b == null) return def;
            Object o = b.get(key);
            if (o == null) return def;
            if (o instanceof byte[]) return new String((byte[]) o, "UTF-8");
            return String.valueOf(o);
        } catch (Throwable t) {
            return def;
        }
    }
}
