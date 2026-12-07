# 解除对魔改高德 HUD 投图的屏蔽（把所有指向 9699 的 nat 规则删掉）

$rules = adb shell "iptables -t nat -S OUTPUT" | Select-String -SimpleMatch "9699"
if (-not $rules) {
    Write-Host "没有找到 9699 规则，可能本来就没屏蔽" -ForegroundColor Yellow
    exit 0
}
foreach ($r in $rules) {
    $cmd = $r.ToString().Trim() -replace '^-A', '-D'
    Write-Host "删除: $cmd"
    adb shell "iptables -t nat $cmd"
}
Write-Host "删完后的 nat OUTPUT："
adb shell "iptables -t nat -S OUTPUT"
