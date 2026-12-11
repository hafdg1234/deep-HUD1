package com.hudlab.diag;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.util.List;
import java.util.function.IntConsumer;

/** 布局编辑：预览 + 折叠组 + 滑块/微调，改完一键写日志 */
public class EditorActivity extends Activity {

    private HudConfig cfg;
    private PreviewView preview;
    private final HudRenderer renderer = new HudRenderer();
    private AmapState state;
    private HudUdp udp;
    private int seq = 1;
    private boolean pushLive = true;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView logView;
    private LinearLayout logBody;
    private TextView dirtyTag;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        cfg = HudConfig.load(this);
        MainActivity.sEditorOpen = true;

        // 布局编辑固定用“演示数据”，保证所有元素都能看见、能调位置
        state = new AmapState();
        state.curSpeed = 68;
        state.limitedSpeed = 70;
        state.remainDis = 11800;
        state.remainTime = 900;
        state.segRemainDis = 263;
        state.segRemainTime = 40;
        state.icon = 3;
        state.etaText = "预计18:52到达";
        state.naviActive = true;
        state.putLight(1, 1, 12);
        state.putLight(2, 4, 25);
        state.putLight(4, 3, 8);
        state.laneIcons = new int[]{16, 15, 32};
        state.laneAdvised = new boolean[]{true, true, false};
        state.laneValid = true;
        state.fuelL = 26.0f;
        state.dteKm = 156f;
        state.ifeLH = 0.9f;
        state.vSpeed = 68f;
        state.vSpeedLimit = 70;
        udp = MainActivity.sUdp;

        setContentView(buildUi());
        XLog.setListener(new XLog.Listener() {
            public void onLine(final String s) {
                handler.post(new Runnable() {
                    public void run() {
                        if (logView != null) {
                            logView.append(s + "\n");
                            if (logView.getText().length() > 20000) {
                                logView.setText(logView.getText().subSequence(10000, logView.getText().length()));
                            }
                        }
                    }
                });
            }
        });
        XLog.line("布局编辑已打开，目标 " + (udp == null ? "(未连接)" : udp.host() + ":" + udp.port()));
        renderNow();
    }

    // ---------------- UI ----------------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0C1016);

        preview = new PreviewView(this);
        root.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));

        dirtyTag = new TextView(this);
        dirtyTag.setTextSize(11);
        dirtyTag.setTextColor(0xFF7FD1FF);
        dirtyTag.setPadding(dp(8), dp(2), dp(8), dp(2));
        dirtyTag.setText("拖动即时生效（点保存才写盘）");
        root.addView(dirtyTag);

        ScrollView sc = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        // 底板 / 安全区
        LinearLayout g0 = group(list, "底板 / 安全区（态势感知留空）");
        row(g0, "SR 左边界", cfg.safeRightX, 0, 480, v -> cfg.safeRightX = v);
        row(g0, "SR 右边界", cfg.bandVertX1, 0, 480, v -> cfg.bandVertX1 = v);
        row(g0, "SR 下边界", cfg.bandRightY, 0, 240, v -> cfg.bandRightY = v);
        row(g0, "ACC 下沿", cfg.bandVertY, 0, 240, v -> cfg.bandVertY = v);
        row(g0, "左底板顶边", cfg.bandY, 0, 240, v -> cfg.bandY = v);
        row(g0, "左底板右缘", cfg.bandX2, 0, 480, v -> cfg.bandX2 = v);
        row(g0, "底板不透明", cfg.bandAlpha, 0, 255, v -> cfg.bandAlpha = v);

        LinearLayout g1 = group(list, "预计到达卡");
        row(g1, "X", cfg.etaX, 0, 480, v -> cfg.etaX = v);
        row(g1, "Y", cfg.etaY, 0, 240, v -> cfg.etaY = v);
        row(g1, "宽", cfg.etaW, 40, 300, v -> cfg.etaW = v);
        row(g1, "高", cfg.etaH, 30, 200, v -> cfg.etaH = v);

        LinearLayout g2 = group(list, "车速");
        row(g2, "X", cfg.speedX, 0, 480, v -> cfg.speedX = v);
        row(g2, "Y", cfg.speedY, 0, 240, v -> cfg.speedY = v);
        row(g2, "字号", cfg.speedSize, 20, 110, v -> cfg.speedSize = v);
        row(g2, "km/h Y", cfg.unitY, 0, 240, v -> cfg.unitY = v);

        LinearLayout g3 = group(list, "时间");
        row(g3, "X", cfg.clockX, 0, 480, v -> cfg.clockX = v);
        row(g3, "Y", cfg.clockY, 0, 240, v -> cfg.clockY = v);
        row(g3, "字号", cfg.clockSize, 8, 60, v -> cfg.clockSize = v);

        LinearLayout g4 = group(list, "油量条");
        row(g4, "起点 X", cfg.fuelX1, 0, 480, v -> cfg.fuelX1 = v);
        row(g4, "终点 X", cfg.fuelX2, 0, 480, v -> cfg.fuelX2 = v);
        row(g4, "Y", cfg.fuelY, 0, 240, v -> cfg.fuelY = v);
        row(g4, "文字字号", cfg.fuelTextSize, 6, 30, v -> cfg.fuelTextSize = v);
        row(g4, "油箱容积", cfg.fuelCapacity, 30, 120, v -> cfg.fuelCapacity = v);
        check(g4, "显示瞬时油耗", cfg.showFuelEco, v -> cfg.showFuelEco = v);

        LinearLayout g5 = group(list, "限速牌");
        row(g5, "X", cfg.limitX, 0, 480, v -> cfg.limitX = v);
        row(g5, "Y", cfg.limitY, 0, 240, v -> cfg.limitY = v);
        row(g5, "半径", cfg.limitR, 6, 40, v -> cfg.limitR = v);

        LinearLayout g6 = group(list, "转向箭头");
        row(g6, "X", cfg.turnX, 0, 480, v -> cfg.turnX = v);
        row(g6, "Y", cfg.turnY, 0, 240, v -> cfg.turnY = v);
        row(g6, "尺寸", cfg.turnSize, 8, 60, v -> cfg.turnSize = v);

        LinearLayout g7 = group(list, "转向距离");
        row(g7, "X", cfg.turnDistX, 0, 480, v -> cfg.turnDistX = v);
        row(g7, "Y", cfg.turnDistY, 0, 240, v -> cfg.turnDistY = v);
        row(g7, "字号", cfg.turnDistSize, 8, 40, v -> cfg.turnDistSize = v);

        LinearLayout g8 = group(list, "剩余里程条");
        row(g8, "起点 X", cfg.distX1, 0, 480, v -> cfg.distX1 = v);
        row(g8, "终点 X", cfg.distX2, 0, 480, v -> cfg.distX2 = v);
        row(g8, "Y", cfg.distY, 0, 240, v -> cfg.distY = v);

        LinearLayout g9 = group(list, "红绿灯");
        row(g9, "X", cfg.lightX, 0, 480, v -> cfg.lightX = v);
        row(g9, "Y", cfg.lightY, 0, 240, v -> cfg.lightY = v);
        row(g9, "箭头尺寸", cfg.lightSize, 8, 60, v -> cfg.lightSize = v);
        row(g9, "行距", cfg.lightRowGap, 10, 80, v -> cfg.lightRowGap = v);
        row(g9, "读秒偏移", cfg.cdDx, 0, 80, v -> cfg.cdDx = v);
        row(g9, "读秒字号", cfg.cdSize, 6, 40, v -> cfg.cdSize = v);
        row(g9, "读秒倍率%", Math.round(cfg.lightCdScale * 100), 50, 200,
                v -> cfg.lightCdScale = v / 100f);

        LinearLayout gMap = group(list, "高德地图窗（截帧借用）");
        check(gMap, "启用地图小窗", cfg.showAmap, v -> cfg.showAmap = v);
        row(gMap, "源 X", cfg.amapSrcX, 0, 480, v -> cfg.amapSrcX = v);
        row(gMap, "源 Y", cfg.amapSrcY, 0, 240, v -> cfg.amapSrcY = v);
        row(gMap, "源 宽", cfg.amapSrcW, 20, 480, v -> cfg.amapSrcW = v);
        row(gMap, "源 高", cfg.amapSrcH, 20, 240, v -> cfg.amapSrcH = v);
        row(gMap, "贴 X", cfg.amapDstX, 0, 480, v -> cfg.amapDstX = v);
        row(gMap, "贴 Y", cfg.amapDstY, 0, 240, v -> cfg.amapDstY = v);

        LinearLayout g10 = group(list, "车道箭头");
        row(g10, "中心 X", cfg.laneX, 0, 480, v -> cfg.laneX = v);
        row(g10, "顶部 Y", cfg.laneY, 0, 240, v -> cfg.laneY = v);
        row(g10, "尺寸", cfg.laneSize, 8, 60, v -> cfg.laneSize = v);

        sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // 操作条
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(6), dp(4), dp(6), dp(4));
        bar.addView(btn("保存并写日志", new View.OnClickListener() {
            public void onClick(View v) { saveAndLog(); }
        }), lp());
        bar.addView(btn("导出日志", new View.OnClickListener() {
            public void onClick(View v) {
                String p = XLog.exportCopy();
                XLog.line(p == null ? "导出失败" : "已导出: " + p);
            }
        }), lp());
        bar.addView(btn("关闭", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        }), lp());
        root.addView(bar);

        LinearLayout bar2 = new LinearLayout(this);
        bar2.setOrientation(LinearLayout.HORIZONTAL);
        bar2.setPadding(dp(6), 0, dp(6), dp(2));
        CheckBox cb = new CheckBox(this);
        cb.setChecked(true);
        cb.setText("实时推送 HUD");
        cb.setTextSize(11);
        cb.setTextColor(0xFFAEC3D6);
        cb.setOnCheckedChangeListener((b, checked) -> pushLive = checked);
        bar2.addView(cb, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar2);

        // 日志折叠区
        logBody = group(root, "运行日志");
        logView = new TextView(this);
        logView.setTextSize(9);
        logView.setTextColor(0xFFB9E7C8);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setMovementMethod(new ScrollingMovementMethod());
        logBody.addView(logView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(110)));

        return root;
    }

    private LinearLayout.LayoutParams lp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.rightMargin = dp(4);
        return p;
    }

    private Button btn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(10);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    /** 折叠组：点标题展开/收起 */
    private LinearLayout group(LinearLayout parent, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(9), dp(8), dp(9));
        head.setBackgroundColor(0xFF1B232C);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13);
        t.setTextColor(0xFFE6EEF5);
        head.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView arrow = new TextView(this);
        arrow.setText("　▸");
        arrow.setTextSize(13);
        arrow.setTextColor(0xFF8FB8D8);
        head.addView(arrow);

        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(8), dp(2), dp(8), dp(6));
        body.setVisibility(View.GONE);

        head.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean open = body.getVisibility() == View.VISIBLE;
                body.setVisibility(open ? View.GONE : View.VISIBLE);
                arrow.setText(open ? "　▸" : "　▾");
            }
        });

        box.addView(head);
        box.addView(body);
        parent.addView(box);
        return body;
    }

    /** 一行：名称 - [滑块] + 数值 */
    private void row(LinearLayout body, String label, int value, int min, int max, final IntConsumer setter) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextSize(11);
        name.setTextColor(0xFFAEC3D6);
        name.setLayoutParams(new LinearLayout.LayoutParams(dp(70),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        final TextView val = new TextView(this);
        val.setText(String.valueOf(value));
        val.setTextSize(11);
        val.setTextColor(Color.WHITE);
        val.setGravity(Gravity.CENTER);
        val.setLayoutParams(new LinearLayout.LayoutParams(dp(32),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        final SeekBar sb = new SeekBar(this);
        sb.setMax(Math.max(1, max - min));
        sb.setProgress(Math.max(0, Math.min(max - min, value - min)));
        sb.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button minus = small("-");
        Button plus = small("+");

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int v = min + p;
                val.setText(String.valueOf(v));
                setter.accept(v);
                onChange();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { onChange(); }
        });

        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int p = sb.getProgress() - 1;
                if (p < 0) p = 0;
                sb.setProgress(p);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int p = sb.getProgress() + 1;
                if (p > sb.getMax()) p = sb.getMax();
                sb.setProgress(p);
            }
        });

        r.addView(name);
        r.addView(minus);
        r.addView(sb);
        r.addView(plus);
        r.addView(val);
        body.addView(r);
    }

    /** 一行开关 */
    private void check(LinearLayout body, String label, boolean value, java.util.function.Consumer<Boolean> setter) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setTextSize(11);
        cb.setTextColor(0xFFAEC3D6);
        cb.setChecked(value);
        cb.setOnCheckedChangeListener((b, checked) -> {
            setter.accept(checked);
            onChange();
        });
        body.addView(cb);
    }

    private Button small(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
        return b;
    }

    // ---------------- 渲染 / 推送 ----------------

    private void onChange() {
        dirtyTag.setText("已修改（未保存）");
        handler.removeCallbacks(renderTask);
        handler.postDelayed(renderTask, 100);
    }

    private final Runnable renderTask = new Runnable() {
        public void run() {
            renderNow();
        }
    };

    private void renderNow() {
        try {
            Bitmap b = renderer.render(state, cfg, 62);
            preview.show(b, cfg);
            if (pushLive && udp != null) {
                final int[] px = new int[HudRenderer.W * HudRenderer.H];
                b.getPixels(px, 0, HudRenderer.W, 0, 0, HudRenderer.W, HudRenderer.H);
                final int s = seq++;
                new Thread(new Runnable() {
                    public void run() {
                        try {
                            byte[] png = Png.encodeFast(px, HudRenderer.W, HudRenderer.H);
                            udp.send(HudProto.hud1Empty(s));
                            List<byte[]> chunks = HudProto.hudiChunks(png, 1, 0, 0,
                                    HudRenderer.W, HudRenderer.H, 1200);
                            udp.sendAll(chunks, 1);
                        } catch (Throwable ignored) {
                        }
                    }
                }, "editor-push").start();
            }
        } catch (Throwable t) {
            XLog.line("预览渲染失败: " + t);
        }
    }

    private void saveAndLog() {
        cfg.save(this);
        String js = readFile(HudConfig.file(this));
        XLog.line("LAYOUT_JSON " + (js == null ? "{}" : js.replace("\n", " ").replace("\r", " ")));
        dirtyTag.setText("已保存 → " + HudConfig.file(this).getAbsolutePath());
        Toast.makeText(this, "已保存并写入日志", Toast.LENGTH_SHORT).show();
    }

    private String readFile(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] b = new byte[(int) f.length()];
            int n = in.read(b);
            in.close();
            return new String(b, 0, n, "UTF-8");
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        MainActivity.sEditorOpen = false;
        handler.removeCallbacksAndMessages(null);
        XLog.setListener(null);
    }
}
