# 一键启动开发环境（后端 8080 + 前端 5173）
# 用法：pwsh -File scripts\dev.ps1
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

$javaHome = $env:JAVA_HOME
if (-not (Test-Path "$javaHome\bin\java.exe") -or -not ((& "$javaHome\bin\java.exe" -version 2>&1) -join "`n" -match '"(1[7-9]|2[0-9])')) {
    $candidate = "D:\develop\tools\Java\jdk-17.0.21+9"
    if (Test-Path "$candidate\bin\java.exe") {
        $env:JAVA_HOME = $candidate
        Write-Host "JAVA_HOME -> $candidate" -ForegroundColor Yellow
    } else {
        Write-Warning "未找到 JDK 17，请先设置 JAVA_HOME（项目需要 Java 17+）"
    }
}
$mvn = "D:\develop\tools\apache-maven-3.9.16\bin\mvn.cmd"
if (-not (Test-Path $mvn)) { $mvn = "mvn" }

Write-Host "==> 启动后端 http://127.0.0.1:8080/api" -ForegroundColor Cyan
$backend = Start-Process -FilePath $mvn -ArgumentList "-B","spring-boot:run" `
    -WorkingDirectory "$root\backend" -PassThru -NoNewWindow

Write-Host "==> 启动前端 http://127.0.0.1:5173" -ForegroundColor Cyan
$frontend = Start-Process -FilePath "npm" -ArgumentList "run","dev" `
    -WorkingDirectory "$root\frontend" -PassThru -NoNewWindow

Write-Host ""
Write-Host "后端 PID=$($backend.Id)  前端 PID=$($frontend.Id)" -ForegroundColor Green
Write-Host "演示账号 admin@astra.dev / admin123"
Write-Host "按 Ctrl+C 退出（子进程需手动结束：taskkill /PID <pid> /T /F）"
