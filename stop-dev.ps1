# PrintMall 개발 서버 포트 종료 (8082 Spring, 5180 Vite)
param(
  [int[]]$Ports = @(8082, 5180)
)

$ErrorActionPreference = "Continue"
Write-Host "=== PrintMall 개발 서버 종료 ===" -ForegroundColor Cyan

foreach ($port in $Ports) {
  $pids = @()
  netstat -ano 2>$null | Select-String ":$port\s+.*LISTENING" | ForEach-Object {
    if ($_.Line -match "\s(\d+)\s*$") { $pids += [int]$Matches[1] }
  }
  $pids = $pids | Select-Object -Unique
  if (-not $pids) {
    Write-Host "  :$port  — 사용 중 아님"
    continue
  }
  foreach ($procId in $pids) {
    $name = (Get-Process -Id $procId -ErrorAction SilentlyContinue).ProcessName
    Write-Host "  :$port  PID $procId ($name) 종료"
    Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue
  }
}

Write-Host "완료."
