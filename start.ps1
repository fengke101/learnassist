# 学习助手 · 单机一键启动（需要 Docker Desktop）
#   用法：右键「使用 PowerShell 运行」，或先执行 Set-ExecutionPolicy -Scope Process Bypass 再 .\\start.ps1
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $MyInvocation.MyCommand.Path)

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
  Write-Host '未检测到 Docker。请先安装 Docker Desktop：https://www.docker.com/products/docker-desktop/'
  exit 1
}

Write-Host '正在构建并启动（首次构建可能需要几分钟）...'
docker compose up -d --build

Write-Host '等待后端就绪...'
$ok = $false
for ($i = 0; $i -lt 90; $i++) {
  try {
    $r = Invoke-WebRequest -UseBasicParsing -Uri 'http://localhost:9090/api/health' -TimeoutSec 2
    if ($r.StatusCode -eq 200) { $ok = $true; break }
  } catch { }
  Start-Sleep -Seconds 2
}

if ($ok) {
  Write-Host '已启动：http://localhost:9090'
  Start-Process 'http://localhost:9090'
} else {
  Write-Host '后端尚未就绪，查看日志：docker compose logs -f app'
}
