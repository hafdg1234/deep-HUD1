# HudDiag —— 哈弗大狗 HUD（V1：可调布局的完整界面）
U=$(pm list packages -U | grep -i autonavi | sed 's/.*uid://')
echo uid=$U
iptables -t nat -I OUTPUT 1 -p udp -d 192.168.10.1 --dport 9508 -m owner --uid-owner $U -j REDIRECT --to-ports 9600
iptables -t nat -S OUTPUT | grep 9600

单 APK，两种模式：

- **诊断模式**：探活 / 推网格 / 广播 dump / CarProperty 属性表 / telnet 探针
- **HUD 模式**：全画布自绘 480×240 界面（SU7 风格），坐标从 `layout.json` 读，**改坐标不用重新打包**

日志：`/sdcard/Android/data/com.hudlab.diag/files/logs/hud_*.log`
布局：`/sdcard/Android/data/com.hudlab.diag/files/layout.json`（首次启动自动生成）

---

## 构建（GitHub Actions，无需本地 SDK）

把 `HudDiag/` 全部内容推到仓库根目录（`.github/workflows/build.yml` 必须带上），
Actions → **build-apk** → Artifacts → `HudDiag-debug` 解压得 `app-debug.apk`。

```powershell
adb install -r app-debug.apk
adb shell am start -n com.hudlab.diag/.MainActivity
```

参数：AGP 8.5.2 / Gradle 8.7 / JDK 17 / compileSdk 34 / minSdk 28 / targetSdk 28，零第三方依赖。

---

## 上车流程

1. 退出「西瓜投屏」「投屏助手」等会抢 HUD 通道的 App
2. 打开 App → 自动开始收高德广播 → 点 **开始 HUD**
3. 需要微调 → 改 `layout.json` → `adb push` → 点 **重载布局**（不用重启）

```powershell
adb pull /sdcard/Android/data/com.hudlab.diag/files/layout.json .\layout.json
#   改完
adb push .\layout.json /sdcard/Android/data/com.hudlab.diag/files/layout.json
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS   # 可选，唤回 App
```

---

## 按钮

| 按钮 | 作用 |
|---|---|
| **开始 HUD / 停止 HUD** | 200ms 渲染，内容变化才重编 PNG；停止时自动清屏 |
| **清屏** | `HUD1 mode=0` + `HUDI clear=1` |
| **探活** | 发 `HUDH`，打印原始应答 hex |
| **重载布局** | 重新读 `layout.json` |
| **推网格** | 静态标定图（其余全透明），用来量原厂元素位置 |
| **广播dump** | 打开后把高德每条广播的所有 extras 写日志（很占体积，平时关） |
| **属性表** | 打印本车 `VehiclePropertyIds` 的 id/名称对照表 |
| **直读车速油量** | 按属性名直接读（绕过 `getPropertyList()` 的权限过滤） |
| **telnet 探针** | 连 `192.168.10.1:23`，试 root/root、root/717，跑 `id` / `uname -a` / `ls /persistence/hud_overlay` / `pidin` / `which pps` |
| **布局编辑** | 打开独立的可视化调参页：预览 + 折叠组 + 滑块/±微调，改完点「保存并写日志」 |
| **屏蔽高德HUD** | 把高德 uid 发往 9508 的 UDP 重定向到死端口 9699；App 无 su 时会打印命令，用 PC 跑 `tools/block_amap_hud.ps1` |

---

## 和魔改高德抢 HUD 通道

魔改高德部署心跳后会**持续推送它自己的车道/灯整图**，覆盖我们推的画面，界面里关不掉。
解决：按 uid 把它的 UDP 重定向到死端口。

```powershell
powershell -ExecutionPolicy Bypass -File .\tools\block_amap_hud.ps1
powershell -ExecutionPolicy Bypass -File .\tools\unblock_amap_hud.ps1   # 恢复
```

规则不落盘，**重启后要重跑一次**。只影响它投 HUD，广播（`10001`/`60073`/`13012`）照常发。

---

## 布局编辑页

主界面点「布局编辑」进入，结构：

1. 顶部 **预览**：480×240 缩小显示，红虚线=态势感知留空区，橙虚线=ACC 区，绿线=底板边界，棋盘格处为透明像素
2. 中间 **折叠组**：底板/安全区、预计到达卡、车速、时间、油量条、限速牌、转向箭头、转向距离、剩余里程条、红绿灯、车道箭头
3. 每项：滑块 + `-` / `+` 微调（每次 1）+ 当前值
4. 开关 **实时推送 HUD**：拖动就直接上风挡看效果（编辑期间主页面自动暂停推帧）
5. 底部 **运行日志**折叠区；「保存并写日志」会写 `layout.json` 并向日志追加一行 `LAYOUT_JSON {...}`，把这行发我就能把最终值写成默认

## layout.json

| 键 | 含义 |
|---|---|
| `bandY` / `bandAlpha` | 底部底板顶边 Y / 不透明度（把原厂车速盖住） |
| `speedX` `speedY` `speedSize` | 时速数字（基线居中） |
| `unitY` | `km/h` 的 Y |
| `clockX` `clockY` `clockSize` | 当前时间 |
| `fuelX1` `fuelX2` `fuelY` | 油量条 |
| `limitX` `limitY` `limitR` | 限速牌圆心与半径 |
| `etaX` `etaY` `etaW` `etaH` | 左上 ETA 卡 |
| `turnX` `turnY` `turnSize` | 转向箭头锚点 |
| `turnDistX` `turnDistY` `turnDistSize` | 转向后距离文字 |
| `distX1` `distX2` `distY` | 剩余里程进度条 |
| `lightX` `lightY` `lightSize` | 红绿灯圆盘 |
| `showXxx` | 各元素开关 |

---

## 数据源（全部实测，非猜测）

| 数据 | 来源 |
|---|---|
| 车速 | GPS（1Hz）优先，`CUR_SPEED` 兜底，带缓动 |
| ETA / 剩余里程 / 剩余时间 | `10001`：`ETA_TEXT`、`ROUTE_REMAIN_DIS`、`ROUTE_REMAIN_TIME` |
| 下个转向剩余 | `10001`：`NEXT_SEG_REMAIN_DIS`、`ICON` |
| 限速 | `10001`：`LIMITED_SPEED`（30/40/50/60/70，-1 = 无） |
| 红绿灯 | `60073`：`trafficLightStatus`(1红 4绿) / `dir` / `redLightCountDownSeconds`，本地按时间戳衰减 |
| 灯方向字节 | 1左 2直 3掉头 4右 |
| 车道 | `13012`：`EXTRA_DRIVE_WAY` JSON，`drive_way_lane_Back_icon` 为字符串，≥15 为推荐 |
| 沿途灯数 | `10001`：`routeRemainTrafficLightNum` |
| 油量 | `CarProperty.FUEL_LEVEL`（需权限，拿不到就显示 `--`） |

## 已知限制

- 帧率约 3~5fps（PNG 编码在车机 CPU 上 ~100ms），动态数字够用，平滑动画不够
- 油量需要 CarProperty 权限；`telnet 探针`里的 `pps` 是备选方案
- 地图窗口尚未接入（需要 OSM 矢量路网 + GPS，规划在 P5）
