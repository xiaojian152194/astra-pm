# 打一个可直接上传服务器的发布包：
#   pwsh -File scripts\package-release.ps1 [-Version 0.1.0]
# 产物：releases\astra-pm-<版本>-<日期>.zip
#   源码（可 docker build） + prebuilt（jar + dist，可直接跑） + 部署文档
param(
    [string]$Version = "0.1.0"
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$stamp = Get-Date -Format "yyyyMMdd"
$name = "astra-pm-$Version-$stamp"
$stage = Join-Path $root "releases\$name"
$zip = Join-Path $root "releases\$name.zip"

# ---------- 0. 检查产物是否就绪 ----------
$jar = Join-Path $root "backend\target\astra-pm-$Version.jar"
$distIndex = Join-Path $root "frontend\dist\index.html"
if (-not (Test-Path $jar)) { throw "缺少后端产物：$jar（先执行 cd backend && mvn -DskipTests package）" }
if (-not (Test-Path $distIndex)) { throw "缺少前端产物：$distIndex（先执行 cd frontend && npm run build）" }

$srcNewer = Get-ChildItem (Join-Path $root "backend\src") -Recurse -File |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if ($srcNewer.LastWriteTime -gt (Get-Item $jar).LastWriteTime) {
    throw "后端源码比 jar 新（$($srcNewer.Name)），请重新 mvn package 再打包"
}
$webNewer = Get-ChildItem (Join-Path $root "frontend\src") -Recurse -File |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if ($webNewer.LastWriteTime -gt (Get-Item $distIndex).LastWriteTime) {
    throw "前端源码比 dist 新（$($webNewer.Name)），请重新 npm run build 再打包"
}

# ---------- 1. 清理旧目录 ----------
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Force -Path $stage | Out-Null
if (Test-Path $zip) { Remove-Item $zip -Force }

function Copy-Tree([string]$rel) {
    $src = Join-Path $root $rel
    if (-not (Test-Path $src)) { Write-Warning "跳过不存在的路径：$rel"; return }
    $dst = Join-Path $stage $rel
    New-Item -ItemType Directory -Force -Path (Split-Path $dst -Parent) | Out-Null
    Copy-Item $src -Destination $dst -Recurse -Force
}

# ---------- 2. 源码 ----------
foreach ($rel in @(
    "Dockerfile", ".dockerignore",
    "backend\pom.xml", "backend\Dockerfile", "backend\.dockerignore", "backend\src",
    "frontend\package.json", "frontend\package-lock.json", "frontend\index.html",
    "frontend\vite.config.ts", "frontend\tsconfig.json", "frontend\tsconfig.app.json",
    "frontend\tsconfig.node.json", "frontend\env.d.ts", "frontend\Dockerfile",
    "frontend\nginx.conf", "frontend\.dockerignore", "frontend\src",
    "frontend\.env.development", "frontend\README.md",
    "deploy", "docs", "scripts",
    "README.md", "DEPLOY.md"
)) { Copy-Tree $rel }

# ---------- 3. 预构建产物（给不能联网/不能构建的服务器） ----------
New-Item -ItemType Directory -Force -Path (Join-Path $stage "prebuilt") | Out-Null
Copy-Item $jar (Join-Path $stage "prebuilt") -Force
Copy-Item (Join-Path $root "frontend\dist") (Join-Path $stage "prebuilt\dist") -Recurse -Force

# ---------- 4. 清单 ----------
$manifest = @"
Astra PM $Version 发布包（$stamp）

- 源码：backend/ frontend/ deploy/ docs/ scripts/ Dockerfile README.md DEPLOY.md
- 预构建：prebuilt/astra-pm-$Version.jar、prebuilt/dist/
- 部署说明：DEPLOY.md（三种路线：镜像离线传输 / 服务器构建 / 不用 Docker）

注意：本包不含任何密钥，JWT_SECRET、ADMIN_PASSWORD、LLM_API_KEY、WEKNORA_API_KEY 请在部署时通过环境变量或启动后的设置页配置。
"@
Set-Content -Path (Join-Path $stage "RELEASE.txt") -Value $manifest -Encoding utf8

# ---------- 5. 压缩 ----------
Compress-Archive -Path (Join-Path $stage "*") -DestinationPath $zip -CompressionLevel Optimal
$size = [math]::Round((Get-Item $zip).Length / 1MB, 1)

# ---------- 6. 自检 ----------
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($zip)
$entries = $archive.Entries.Count
$hasJar = ($archive.Entries | Where-Object { $_.FullName -eq "prebuilt/astra-pm-$Version.jar" }).Count -gt 0
$hasDist = ($archive.Entries | Where-Object { $_.FullName -eq "prebuilt/dist/index.html" }).Count -gt 0
$hasDocker = ($archive.Entries | Where-Object { $_.FullName -eq "Dockerfile" }).Count -gt 0
$leaked = $archive.Entries | Where-Object { $_.FullName -match "node_modules|\.git/|backend/data/|logs/" }
$archive.Dispose()

Write-Host ""
Write-Host "发布包：$zip" -ForegroundColor Green
Write-Host "大小：$size MB，条目：$entries"
Write-Host "包含 prebuilt jar：$hasJar ｜ prebuilt/dist：$hasDist ｜ Dockerfile：$hasDocker"
if ($leaked) {
    Write-Warning "包内出现了应排除的目录：$($leaked[0].FullName)"
} else {
    Write-Host "没有夹带 node_modules / .git / data / logs" -ForegroundColor Green
}
Write-Host ""
Write-Host "上传后按 DEPLOY.md 操作，最快的路径：" -ForegroundColor Cyan
Write-Host "  本机：docker build -t astra-pm:$Version . && docker save astra-pm:$Version -o astra-pm-$Version.tar"
Write-Host "  服务器：docker load -i astra-pm-$Version.tar && docker run -d -p 8080:80 -v /opt/astra-data:/app/data -e JWT_SECRET=... astra-pm:$Version"
