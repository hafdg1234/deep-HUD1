package com.hudlab.diag;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;

/**
 * 探测车厂/安波福的车辆接口类是否存在、有哪些方法。
 * 高德就是靠 android.vehicle.listeners.VehicleListenerBase + CAR_ENERGY 拿油量，
 * 如果这些类在本机 framework 里、而且不需要签名权限，我们也能直接用。
 */
public class VendorProbe {

    private static final String[] CLASSES = {
            "android.vehicle.listeners.VehicleListenerBase",
            "android.vehicle.VehiclePropertyIds",
            "android.vehicle.VehicleManager",
            "aptiv.support.car.AptivCarPropertyBase",
            "aptiv.support.car.AptivCarProperty",
            "aptiv.support.car.AptivCar",
            "com.gwm.vehicle.VehicleManager",
            "com.gwm.car.VehicleService",
            "com.hsae.auto.HsaeCarService"
    };

    public void run() {
        new Thread(new Runnable() {
            public void run() {
                XLog.line("==== 厂商车辆接口探测 ====");
                for (String n : CLASSES) dump(n);
                XLog.line("==== 探测结束 ====");
            }
        }, "vendor-probe").start();
    }

    private void dump(String name) {
        try {
            Class<?> c = Class.forName(name);
            Class<?> sup = c.getSuperclass();
            XLog.line("✓ " + name + "  (super=" + (sup == null ? "null" : sup.getName()) + ")");

            for (Constructor<?> k : c.getDeclaredConstructors()) {
                XLog.line("   ctor " + params(k.getParameterTypes()));
            }
            int n = 0;
            for (Method m : c.getDeclaredMethods()) {
                if (n++ > 40) {
                    XLog.line("   … 方法过多，已截断");
                    break;
                }
                XLog.line("   " + Modifier.toString(m.getModifiers() & Modifier.methodModifiers())
                        + " " + m.getReturnType().getSimpleName()
                        + " " + m.getName() + "(" + params(m.getParameterTypes()) + ")");
            }
        } catch (Throwable t) {
            XLog.line("✗ " + name + " 不存在（" + t.getClass().getSimpleName() + "）");
        }
    }

    private static String params(Class<?>[] ps) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ps.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(ps[i].getSimpleName());
        }
        return sb.toString();
    }
}
