# 屏蔽魔改高德向 HUD 投图（它部署心跳后会一直推车道/灯，覆盖我们推的整图）
# 原理：把「高德那个 uid 发往 192.168.10.1:9508 的 UDP」重定向到死端口 9699，
#       我们自己的包 uid 不同，不受影响。重启后规则丢失，需要重跑一次。
# 前提：adb 以 root 运行（adb root 或车机 adbd 默认 root）

$pkg = "com.autonavi.amapauto"

$line = adb shell "pm list packages -U" | Select-String -SimpleMatch $pkg | Select-Object -First 1
if (-not $line) {
    Write-Host "找不到包 $pkg，先确认车机上高德的包名" -ForegroundColor Red
    exit 1
}
$text = $line.ToString()
$uid = ($text -split 'uid:')[1].Trim()
Write-Host "高德 $pkg  uid = $uid"

$rule = "iptables -t nat -I OUTPUT 1 -p udp -d 192.168.10.1 --dport 9508 -m owner --uid-owner $uid -j REDIRECT --to-ports 9699"
Write-Host "执行: $rule"
adb shell $rule

Write-Host "校验（应能看到 9699 那一行）："
adb shell "iptables -t nat -S OUTPUT | grep 9699"
