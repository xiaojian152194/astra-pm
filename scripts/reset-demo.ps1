# 重置演示数据：停止后端 → 删除 H2 文件 → 重新启动即自动播种
# 用法：pwsh -File scripts\reset-demo.ps1
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$db = Join-Path $root "backend\data\astra-pm.mv.db"
$trace = Join-Path $root "backend\data\astra-pm.trace.db"

$running = Get-Process -Name java -ErrorAction SilentlyContinue |
    Where-Object { $_.Path -like "*jdk-17*" }
if ($running) {
    Write-Warning "检测到正在运行的 Java 进程（可能是后端）：$($running.Id -join ', ')"
    Write-Warning "请先停止后端再执行本脚本，否则数据库文件被占用。"
    exit 1
}

foreach ($f in @($db, $trace)) {
    if (Test-Path $f) {
        Remove-Item $f -Force
        Write-Host "已删除 $f" -ForegroundColor Yellow
    }
}
$uploads = Join-Path $root "backend\data\uploads"
if (Test-Path $uploads) {
    Remove-Item $uploads -Recurse -Force
    Write-Host "已清空 uploads" -ForegroundColor Yellow
}
Write-Host "完成。重新启动后端即可重新播种演示数据（admin@astra.dev / admin123）" -ForegroundColor Green
