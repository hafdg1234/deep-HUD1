package com.hudlab.diag;

import android.content.Context;
import android.os.Handler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用反射读 android.car（CarPropertyManager）：
 * 1) 首次启动 dump 本车全部 propId + 名称（这就是别人那个 hud_propids.txt 的来源）
 * 2) 之后每秒轮询车速/油耗/续航等关键字属性
 * 全部走反射，不依赖 android.car 编译期类。
 */
public class CarProbe {

    private static final String[] KEYWORDS = {
            "PERF_VEHICLE_SPEED", "FUEL", "RANGE", "GEAR", "ENGINE", "BATTERY",
            "EV_", "ODOMETER", "INSTANT", "TRIP", "ADC"
    };

    private final Context ctx;
    private Object car;
    private Object pm;
    private final Map<Integer, String> names = new HashMap<Integer, String>();
    private final List<Integer> watch = new ArrayList<Integer>();
    private Thread thread;
    private volatile boolean running;

    public CarProbe(Context ctx) {
        this.ctx = ctx;
    }

    public boolean isRunning() {
        return running;
    }

    private Object call(Object target, String name, Class<?>[] types, Object[] args) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(name, types);
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 连接 Car 服务并枚举属性；成功返回 true */
    public boolean connect() {
        try {
            Class<?> carCls = Class.forName("android.car.Car");
            Object c = null;
            // 依次尝试 (Context) / (Context, Handler) / (Context, Handler, *listener=null)
            try {
                Method m = carCls.getMethod("createCar", Context.class);
                c = m.invoke(null, ctx);
            } catch (Throwable ignored) {}
            if (c == null) {
                try {
                    Method m = carCls.getMethod("createCar", Context.class, Handler.class);
                    c = m.invoke(null, ctx, null);
                } catch (Throwable ignored) {}
            }
            if (c == null) {
                for (Method m : carCls.getMethods()) {
                    if (!"createCar".equals(m.getName())) continue;
                    Class<?>[] ps = m.getParameterTypes();
                    if (ps.length >= 2 && ps[0] == Context.class) {
                        Object[] args = new Object[ps.length];
                        args[0] = ctx;
                        for (int i = 1; i < ps.length; i++) args[i] = null;
                        try { c = m.invoke(null, args); } catch (Throwable ignored) {}
                        if (c != null) break;
                    }
                }
            }
            if (c == null) {
                XLog.line("CarProbe: createCar 全部失败（本机可能不是 Automotive）");
                return false;
            }
            call(c, "connect", new Class<?>[0], new Object[0]);
            Object p = call(c, "getCarManager", new Class<?>[]{String.class}, new Object[]{"property"});
            if (p == null) {
                XLog.line("CarProbe: getCarManager(property)=null");
                return false;
            }
            car = c;
            pm = p;
            XLog.line("CarProbe: 已连接 car_service，pm=" + p.getClass().getName());
            loadNames();
            enumerate();
            return true;
        } catch (Throwable t) {
            XLog.line("CarProbe.connect 异常: " + t);
            return false;
        }
    }

    private void loadNames() {
        try {
            Class<?> ids = Class.forName("android.car.VehiclePropertyIds");
            for (Field f : ids.getFields()) {
                if (f.getType() != int.class) continue;
                try {
                    names.put(f.getInt(null), f.getName());
                } catch (Throwable ignored) {}
            }
            XLog.line("CarProbe: 载入 VehiclePropertyIds 名称 " + names.size() + " 条");
        } catch (Throwable t) {
            XLog.line("CarProbe: VehiclePropertyIds 不可用(" + t + ")，只能用十六进制 id");
        }
    }

    private void enumerate() {
        Object list = call(pm, "getPropertyList", new Class<?>[0], new Object[0]);
        if (!(list instanceof List)) {
            XLog.line("CarProbe: getPropertyList 不可用");
            return;
        }
        List<?> l = (List<?>) list;
        XLog.line("==== 本车 CarProperty 清单（共 " + l.size() + " 条）====");
        List<String> rows = new ArrayList<String>();
        for (Object cfg : l) {
            Object idObj = call(cfg, "getPropertyId", new Class<?>[0], new Object[0]);
            if (!(idObj instanceof Integer)) continue;
            int id = (Integer) idObj;
            String nm = names.get(id);
            rows.add("0x" + String.format("%04X", id) + "  " + (nm == null ? "(未知)" : nm));
            if (nm != null) {
                for (String k : KEYWORDS) {
                    if (nm.contains(k)) { watch.add(id); break; }
                }
            }
        }
        Collections.sort(rows);
        for (String r : rows) XLog.line("  " + r);
        XLog.line("==== 清单结束；关注属性 " + watch.size() + " 个 ====");
        for (int id : watch) XLog.line("  watch 0x" + String.format("%04X", id) + " " + names.get(id));
    }

    /** 读一个属性，兼容多种方法签名 */
    private String read(int id) {
        Object v = null;
        String how = null;
        try {
            Method m = pm.getClass().getMethod("getPropertyValue", int.class);
            v = m.invoke(pm, id);
            how = "getPropertyValue(int)";
        } catch (Throwable ignored) {}
        if (v == null) {
            try {
                Method m = pm.getClass().getMethod("getPropertyValue", int.class, int.class);
                v = m.invoke(pm, id, 0);
                how = "getPropertyValue(int,int)";
            } catch (Throwable ignored) {}
        }
        if (v == null) {
            try {
                Method m = pm.getClass().getMethod("get", int.class);
                v = m.invoke(pm, id);
                how = "get(int)";
            } catch (Throwable ignored) {}
        }
        if (v == null) return null;
        Object val = call(v, "getValue", new Class<?>[0], new Object[0]);
        return (how == null ? "?" : how) + " -> " + String.valueOf(val);
    }

    /** 打印本车 VehiclePropertyIds 的 id/名称对照表（这就是别人那个 hud_propids.txt 的内容） */
    public void dumpIdTable() {
        if (pm == null && !connect()) return;
        XLog.line("==== VehiclePropertyIds id/名称 对照表（" + names.size() + " 条）====");
        List<Integer> ids = new ArrayList<Integer>(names.keySet());
        Collections.sort(ids);
        for (int id : ids) {
            XLog.line("  0x" + String.format("%04X", id) + "  " + names.get(id));
        }
        XLog.line("==== 对照表结束 ====");
    }

    private int idOf(String name) {
        for (Map.Entry<Integer, String> e : names.entrySet()) {
            if (name.equals(e.getValue())) return e.getKey();
        }
        return -1;
    }

    /** 按名字直读一个属性（绕过 getPropertyList 的权限过滤） */
    public String readByName(String name) {
        if (pm == null && !connect()) return null;
        int id = idOf(name);
        if (id < 0) return "(无此属性)";
        try {
            return read(id);
        } catch (Throwable t) {
            return "ERR " + t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    /** 把关注的属性一次性直读，结果写日志 */
    public void directRead() {
        if (pm == null && !connect()) return;
        String[] want = {
                "PERF_VEHICLE_SPEED", "PERF_VEHICLE_SPEED_DISPLAY",
                "FUEL_LEVEL", "FUEL_LEVEL_LOW", "RANGE_REMAINING",
                "INSTANT_FUEL_ECONOMY", "ENGINE_OIL_LEVEL", "GEAR",
                "EV_BATTERY_LEVEL", "EV_RANGE_REMAINING", "ODOMETER",
                "ENGINE_COOLANT_TEMP", "HVAC_FAN_SPEED"
        };
        XLog.line("==== CarProperty 直读 ====");
        for (String n : want) {
            String r = readByName(n);
            if (r == null) continue;
            XLog.line("  " + n + " -> " + r);
        }
        XLog.line("==== 直读结束 ====");
    }

    /** 油量百分比：读 FUEL_LEVEL，0..100 直接当百分比，其它单位返回 -1 */
    public int fuelPct() {
        if (pm == null) return -1;
        try {
            int id = idOf("FUEL_LEVEL");
            if (id < 0) return -1;
            String r = read(id);
            if (r == null) return -1;
            int i = r.indexOf("-> ");
            if (i < 0) return -1;
            String v = r.substring(i + 3).trim();
            float f = Float.parseFloat(v);
            if (f < 0) return -1;
            if (f <= 100f) return (int) f;
            return -1;   // 大于 100 多半是升数，没有油箱容量就算不出百分比
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 扫描全部属性，看哪些真的能读（区分“没这个属性”与“没权限”） */
    public void scanAll() {
        if (pm == null && !connect()) return;
        List<Integer> ids = new ArrayList<Integer>(names.keySet());
        Collections.sort(ids);
        XLog.line("==== 扫描 " + ids.size() + " 个属性的可读性 ====");
        int ok = 0;
        for (int id : ids) {
            String r = null;
            try {
                r = read(id);
            } catch (Throwable t) {
                r = "ERR " + t.getClass().getSimpleName();
            }
            if (r == null) continue;
            ok++;
            XLog.line("  0x" + String.format("%04X", id) + " " + names.get(id) + " -> " + r);
        }
        XLog.line("==== 可读 " + ok + "/" + ids.size() + "（0 就说明整组权限被封）====");
    }

    public void start() {
        if (running) return;
        if (pm == null && !connect()) {
            XLog.line("CarProbe 启动失败");
            return;
        }
        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                Map<Integer, String> last = new HashMap<Integer, String>();
                while (running) {
                    for (int id : watch) {
                        if (!running) break;
                        String v = read(id);
                        if (v == null) continue;
                        String old = last.get(id);
                        if (!v.equals(old)) {
                            last.put(id, v);
                            XLog.line("CAR " + names.get(id) + " = " + v);
                        }
                    }
                    try { Thread.sleep(1000); } catch (Throwable ignored) {}
                }
            }
        }, "car-probe");
        thread.start();
        XLog.line("CarProbe 轮询已启动（1s）");
    }

    public void stop() {
        running = false;
        XLog.line("CarProbe 轮询停止");
    }
}
