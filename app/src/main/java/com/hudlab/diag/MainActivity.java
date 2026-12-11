package com.hudlab.diag;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    /** 给 EditorActivity 复用：同一份状态与 Udp 句柄 */
    public static volatile AmapState sState;
    public static volatile HudUdp sUdp;
    /** 布局编辑页打开时，主页面暂停推帧，避免两边抢画面 */
    public static volatile boolean sEditorOpen;

    private HudUdp udp;
    private NaviSniffer sniffer;
    private CarProbe carProbe;
    private PpsReader pps;
    private HudSniffer hudSniffer;
    private final AmapState state = new AmapState();
    private HudConfig cfg;
    private final HudRenderer renderer = new HudRenderer();

    private EditText ipEt;
    private EditText portEt;
    private TextView logView;
    private TextView statusView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();

    private int seq = 1;
    private int session = 1;
    private boolean hudOn = false;
    private boolean keepalive = true;
    private String lastKey = "";
    private long lastPushMs = 0;
    private int fuelPct = -1;
    private long lastFuelMs = 0;

    private LocationManager lm;
    private int pushOk = 0, pushFail = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        XLog.init(this);
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    XLog.line("!!! 未捕获异常 " + t.getName() + ": " + e);
                    StackTraceElement[] st = e.getStackTrace();
                    for (int i = 0; i < Math.min(st.length, 10); i++) XLog.line("    at " + st[i]);
                } catch (Throwable ignored) {}
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        });
        bindLog();

        cfg = HudConfig.load(this);
        sniffer = new NaviSniffer(this, state);
        sState = state;
        carProbe = new CarProbe(this);
        setContentView(buildUi());
        ensureUdp();

        XLog.line("构建: cfg8 / 2026-12-09d");
        XLog.line("日志: " + XLog.path());
        XLog.line("镜像: " + XLog.mirrorPath());
        XLog.line("目标: " + udp.host() + ":" + udp.port());

        sniffer.start();
        pps = new PpsReader(state);
        pps.start(currentHost(), 23);
        hudSniffer = new HudSniffer(9600);
        hudSniffer.start();
        startGps();
        handler.postDelayed(statusTick, 500);
    }

    // ---------------- UI ----------------

    /** 日志回到本页时重新绑定（EditorActivity 会临时接管） */
    private void bindLog() {
        XLog.setListener(new XLog.Listener() {
            private final StringBuilder buf = new StringBuilder();
            private long lastFlush;

            public void onLine(String s) {
                synchronized (buf) {
                    buf.append(s).append('\n');
                }
                long now = System.currentTimeMillis();
                if (now - lastFlush < 250) return;
                lastFlush = now;
                final String chunk;
                synchronized (buf) {
                    if (buf.length() == 0) return;
                    chunk = buf.toString();
                    buf.setLength(0);
                }
                handler.post(new Runnable() {
                    public void run() {
                        if (logView == null) return;
                        logView.append(chunk);
                        if (logView.getText().length() > 30000) {
                            logView.setText(logView.getText().subSequence(15000, logView.getText().length()));
                        }
                    }
                });
            }
        });
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0C1016);
        root.setPadding(10, 10, 10, 10);

        LinearLayout row0 = new LinearLayout(this);
        row0.setOrientation(LinearLayout.HORIZONTAL);
        ipEt = new EditText(this);
        ipEt.setText("192.168.10.1");
        ipEt.setTextSize(13);
        ipEt.setTextColor(Color.WHITE);
        row0.addView(ipEt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3f));
        portEt = new EditText(this);
        portEt.setText("9508");
        portEt.setTextSize(13);
        portEt.setTextColor(Color.WHITE);
        row0.addView(portEt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row0);

        root.addView(row(new View[]{
                button("开始 HUD", new View.OnClickListener() {
                    public void onClick(View v) { startHud(); }
                }),
                button("停止 HUD", new View.OnClickListener() {
                    public void onClick(View v) { stopHud(); }
                }),
                button("清屏", new View.OnClickListener() {
                    public void onClick(View v) { doClear(); }
                })
        }));

        root.addView(row(new View[]{
                button("探活", new View.OnClickListener() {
                    public void onClick(View v) { doProbe(); }
                }),
                button("重载布局", new View.OnClickListener() {
                    public void onClick(View v) {
                        cfg = HudConfig.load(MainActivity.this);
                        XLog.line("布局已重载");
                    }
                }),
                button("推网格", new View.OnClickListener() {
                    public void onClick(View v) { pushStill(Calib.grid(), "grid"); }
                }),
                button("布局编辑", new View.OnClickListener() {
                    public void onClick(View v) {
                        startActivity(new android.content.Intent(MainActivity.this, EditorActivity.class));
                    }
                })
        }));

        root.addView(row(new View[]{
                button("广播dump", new View.OnClickListener() {
                    public void onClick(View v) { sniffer.setVerbose(!snifferVerbose); snifferVerbose = !snifferVerbose; }
                }),
                button("属性表", new View.OnClickListener() {
                    public void onClick(View v) { carProbe.dumpIdTable(); }
                }),
                button("直读+扫描", new View.OnClickListener() {
                    public void onClick(View v) { carProbe.directRead(); carProbe.scanAll(); }
                }),
                button("厂商接口", new View.OnClickListener() {
                    public void onClick(View v) { new VendorProbe().run(); }
                })
        }));

        root.addView(row(new View[]{
                button("telnet 探针", new View.OnClickListener() {
                    public void onClick(View v) {
                        new TelnetProbe().run(currentHost(), 23);
                    }
                }),
                button("PPS 探测", new View.OnClickListener() {
                    public void onClick(View v) {
                        new TelnetProbe(true).run(currentHost(), 23);
                    }
                }),
                button("屏蔽高德HUD", new View.OnClickListener() {
                    public void onClick(View v) { blockAmapHud(); }
                }),
                button("导出日志", new View.OnClickListener() {
                    public void onClick(View v) {
                        String p = XLog.exportCopy();
                        if (p == null) {
                            XLog.line("导出失败（可能没有存储权限）");
                            android.widget.Toast.makeText(MainActivity.this,
                                    "导出失败，请允许存储权限", android.widget.Toast.LENGTH_LONG).show();
                        } else {
                            XLog.line("日志已导出: " + p);
                            android.widget.Toast.makeText(MainActivity.this,
                                    "已导出到 Download/HudDiag", android.widget.Toast.LENGTH_LONG).show();
                        }
                    }
                }),
                button("清空日志", new View.OnClickListener() {
                    public void onClick(View v) { logView.setText(""); }
                })
        }));

        statusView = new TextView(this);
        statusView.setTextSize(11);
        statusView.setTextColor(0xFF7FD1FF);
        statusView.setTypeface(Typeface.MONOSPACE);
        statusView.setPadding(4, 6, 4, 6);
        statusView.setText("状态: 未开始");
        root.addView(statusView);

        logView = new TextView(this);
        logView.setTextSize(9);
        logView.setTextColor(0xFFB9E7C8);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setMovementMethod(new ScrollingMovementMethod());
        ScrollView sc = new ScrollView(this);
        sc.addView(logView);
        root.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private boolean snifferVerbose = false;

    private LinearLayout row(View[] views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, 6, 0, 0);
        for (View v : views) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = 5;
            r.addView(v, lp);
        }
        return r;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(10);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        return b;
    }

    // ---------------- 网络 ----------------

    private String currentHost() {
        String h = ipEt == null ? "192.168.10.1" : ipEt.getText().toString().trim();
        if (h.length() == 0) h = "192.168.10.1";
        return h;
    }

    private void ensureUdp() {
        String host = currentHost();
        int port = 9508;
        try {
            if (portEt != null) port = Integer.parseInt(portEt.getText().toString().trim());
        } catch (Throwable ignored) {}
        if (udp == null || !udp.host().equals(host) || udp.port() != port) {
            if (udp != null) udp.close();
            udp = new HudUdp(host, port);
            sUdp = udp;
        }
    }

    private void doProbe() {
        new Thread(new Runnable() {
            public void run() {
                ensureUdp();
                XLog.line("探活 -> " + udp.probe());
            }
        }, "probe").start();
    }

    private void doClear() {
        new Thread(new Runnable() {
            public void run() {
                ensureUdp();
                udp.send(HudProto.hud1Clear(seq++));
                udp.send(HudProto.hudiClear(session++));
                XLog.line("已清屏");
            }
        }, "clear").start();
    }

    // ---------------- HUD 主循环 ----------------

    private void startHud() {
        if (hudOn) return;
        hudOn = true;
        lastKey = "";
        XLog.line("HUD 已开始（200ms 渲染 / 1s keepalive）");
        handler.post(hudTick);
    }

    private void stopHud() {
        hudOn = false;
        handler.removeCallbacks(hudTick);
        XLog.line("HUD 已停止");
        doClear();
    }

    private final Runnable hudTick = new Runnable() {
        public void run() {
            if (!hudOn) return;
            if (sEditorOpen) { handler.postDelayed(this, 300); return; }
            try {
                long now = System.currentTimeMillis();
                if (now - lastFuelMs > 5000) {
                    lastFuelMs = now;
                    final int p = carProbe.fuelPct();
                    fuelPct = p;
                }
                state.lightCdScale = cfg.lightCdScale;
                renderer.setAmapFrame(hudSniffer == null ? null : hudSniffer.lastFrame());
                Bitmap b = renderer.render(state, cfg, fuelPct);
                String key = fingerprint();
                if (!key.equals(lastKey) || now - lastPushMs > 2500) {
                    lastKey = key;
                    lastPushMs = now;
                    final int[] px = new int[HudRenderer.W * HudRenderer.H];
                    b.getPixels(px, 0, HudRenderer.W, 0, 0, HudRenderer.W, HudRenderer.H);
                    final int s = seq++;
                    final int sess = session;
                    sender.execute(new Runnable() {
                        public void run() {
                            sendFrame(px, s, sess);
                        }
                    });
                }
            } catch (Throwable t) {
                XLog.line("HUD 渲染异常: " + t);
            }
            handler.postDelayed(this, 200);
        }
    };

    private void sendFrame(int[] px, int s, int sess) {
        try {
            long t0 = System.currentTimeMillis();
            byte[] png = Png.encodeFast(px, HudRenderer.W, HudRenderer.H);
            long t1 = System.currentTimeMillis();
            ensureUdp();
            udp.send(HudProto.hud1Empty(s));           // 先空帧
            List<byte[]> chunks = HudProto.hudiChunks(png, sess, 0, 0, HudRenderer.W, HudRenderer.H, 1200);
            int ok = udp.sendAll(chunks, 1);
            pushOk++;
            if (pushOk <= 12 || pushOk % 20 == 1) {
                XLog.line("帧 ok=" + pushOk + " 失败=" + pushFail + " PNG=" + png.length + "B 编码="
                        + (t1 - t0) + "ms 分片=" + ok + "/" + chunks.size()
                        + " 总=" + (System.currentTimeMillis() - t0) + "ms");
            }
        } catch (Throwable t) {
            pushFail++;
            XLog.line("发送帧失败: " + t);
        }
    }

    private String fingerprint() {
        return state.speedKmh() + "|" + state.limitKmh() + "|" + state.icon + "|"
                + (state.isNavigating() ? "N" : "C") + "|"
                + state.segRemainDis + "|" + state.remainDis + "|" + state.allDis + "|" + state.remainTime + "|"
                + state.lightSummary() + "|"
                + (state.fuelL < 0 ? "-1" : String.format(java.util.Locale.US, "%.1f", state.fuelL)) + "|"
                + (state.dteKm < 0 ? "-1" : String.valueOf(Math.round(state.dteKm))) + "|"
                + (state.laneValid ? state.laneIcons.length : -1) + "|"
                + (System.currentTimeMillis() / 60000) + "|" + (state.etaText == null ? "" : state.etaText);
    }

    // ---------------- 屏蔽高德向 9508 投图 ----------------

    /**
     * 高德部署了心跳后会持续推自己的车道/灯图像，覆盖我们推的整图。
     * 用 iptables 把“高德那个 uid 发往 192.168.10.1:9508 的 UDP”重定向到死端口 9699，
     * 我们自己的包（不同 uid）不受影响。需要 root；没有 su 时把命令打印出来用 adb 执行。
     */
    private void blockAmapHud() {
        new Thread(new Runnable() {
            public void run() {
                String pkgs = execCapture("pm list packages -U | grep -i autonavi");
                XLog.line("高德包: " + (pkgs == null ? "未找到" : pkgs.trim()));
                String uid = null;
                if (pkgs != null) {
                    for (String line : pkgs.split("\n")) {
                        int i = line.indexOf("uid:");
                        if (i >= 0) {
                            uid = line.substring(i + 4).trim();
                            break;
                        }
                    }
                }
                if (uid == null) {
                    XLog.line("推不出高德 uid，先确认包名是否为 com.autonavi.amapauto");
                    return;
                }
                String rule = "iptables -t nat -I OUTPUT 1 -p udp -d 192.168.10.1 --dport 9508 "
                        + "-m owner --uid-owner " + uid + " -j REDIRECT --to-ports 9699";
                String out = execSu(rule);
                if (out == null) {
                    XLog.line("✗ App 内无 su，请在电脑上执行下面这条（只需执行一次，重启后需重做）：");
                    XLog.line("adb shell \"" + rule + "\"");
                } else {
                    XLog.line("✓ 已屏蔽高德 HUDI（uid=" + uid + "）");
                    String chk = execSu("iptables -t nat -S OUTPUT | grep 9699");
                    XLog.line("校验: " + (chk == null ? "?" : chk.trim()));
                }
            }
        }, "block-amap").start();
    }

    /** 普通 shell，返回 stdout+stderr */
    private String execCapture(String cmd) {
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", cmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            int n = 0;
            while ((line = r.readLine()) != null && n++ < 40) sb.append(line).append("\n");
            p.waitFor();
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    /** su -c；无 su 时返回 null */
    private String execSu(String cmd) {
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", "su -c '" + cmd.replace("'", "'\\''") + "'");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            int n = 0;
            while ((line = r.readLine()) != null && n++ < 40) sb.append(line).append("\n");
            p.waitFor();
            String s = sb.toString();
            if (s.contains("su: not found") || s.contains("not found")) return null;
            return s;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- 静态图 ----------------

    private void pushStill(final Bitmap bmp, final String name) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    int w = bmp.getWidth(), h = bmp.getHeight();
                    int[] px = new int[w * h];
                    bmp.getPixels(px, 0, w, 0, 0, w, h);
                    long t0 = System.currentTimeMillis();
                    byte[] png = Png.encode(px, w, h);
                    ensureUdp();
                    udp.send(HudProto.hud1Empty(seq++));
                    List<byte[]> chunks = HudProto.hudiChunks(png, session, 0, 0, w, h, 1200);
                    int ok = udp.sendAll(chunks, 2);
                    XLog.line("推 " + name + " PNG=" + png.length + "B 分片=" + ok + "/" + chunks.size()
                            + " 编码=" + (System.currentTimeMillis() - t0) + "ms");
                } catch (Throwable t) {
                    XLog.line("推图失败: " + t);
                }
            }
        }, "still").start();
    }

    // ---------------- keepalive ----------------

    private final Runnable kaTick = new Runnable() {
        public void run() {
            if (!keepalive) return;
            final int s = seq++;
            new Thread(new Runnable() {
                public void run() {
                    ensureUdp();
                    udp.send(HudProto.hud1Empty(s));
                }
            }, "ka").start();
            handler.postDelayed(this, 500);
        }
    };

    // ---------------- 状态栏 ----------------

    private long lastBarLog;

    private final Runnable statusTick = new Runnable() {
        public void run() {
            if (statusView != null) {
                String oil = state.fuelL >= 0
                        ? (state.fuelPercent() + "%")
                        : "--";
                String dte = state.dteKm >= 0
                        ? String.format(java.util.Locale.US, "%.0fkm", state.dteKm)
                        : "--";
                statusView.setText("车速 " + state.speedKmh() + "(" + state.speedSource() + ")"
                        + "  限速 " + state.limitKmh()
                        + "  油 " + oil + " 续 " + dte
                        + "  PPS " + (state.ppsFresh() ? "ok" : "断")
                        + "  灯 " + state.lightSummary()
                        + "  车道 " + (state.laneValid ? state.laneIcons.length : 0)
                        + "  阿帧 " + (hudSniffer == null ? 0 : hudSniffer.frames())
                        + "  帧 " + pushOk);
            }
            long now = System.currentTimeMillis();
            if (now - lastBarLog > 10000) {
                lastBarLog = now;
                XLog.line("状态 里程条=" + state.remainDis + "/" + state.allDis
                        + " nav=" + state.isNavigating()
                        + " 阿帧数=" + (hudSniffer == null ? 0 : hudSniffer.frames())
                        + " 阿帧龄=" + (hudSniffer == null ? -1 : hudSniffer.ageMs())
                        + " 灯收包=" + state.lightPackets
                        + " 灯=" + state.lightSummary());
            }
            handler.postDelayed(this, 700);
        }
    };

    // ---------------- GPS ----------------

    private void startGps() {
        try {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            }
            lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            LocationListener l = new LocationListener() {
                public void onLocationChanged(Location loc) {
                    if (loc != null && loc.hasSpeed()) state.onGps(loc.getSpeed());
                }
                public void onStatusChanged(String p, int s, Bundle b) {}
                public void onProviderEnabled(String p) {}
                public void onProviderDisabled(String p) {}
            };
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, l);
            XLog.line("GPS 已注册");
        } catch (Throwable t) {
            XLog.line("GPS 注册失败: " + t);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 1) XLog.line("定位权限: " + (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED ? "已授予" : "被拒绝"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindLog();
        cfg = HudConfig.load(this);   // 从布局编辑页返回时拾取新值
        if (keepalive) handler.postDelayed(kaTick, 1000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(kaTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        hudOn = false;
        handler.removeCallbacksAndMessages(null);
        if (sniffer != null) sniffer.stop();
        if (carProbe != null) carProbe.stop();
        if (pps != null) pps.stop();
        if (hudSniffer != null) hudSniffer.stop();
        if (udp != null) {
            udp.send(HudProto.hud1Clear(seq++));
            udp.close();
        }
    }
}
