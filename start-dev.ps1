# PrintMall 로컬 개발 서버 기동
# - Spring Boot : http://127.0.0.1:8082
# - React Vite  : http://127.0.0.1:5180
# 사용: .\start-dev.ps1   또는 start-dev.bat
#
# Vite는 Spring(/api)이 준비된 뒤에만 기동합니다.
# (Spring보다 먼저 뜨면 ECONNREFUSED 8082 프록시 오류가 납니다.)
param(
  [switch]$BackendOnly,
  [switch]$FrontendOnly,
  [switch]$SkipPgCheck,
  [switch]$KillPorts,
  [int]$SpringWaitSec = 180,
  [switch]$OpenBrowser
)

$ErrorActionPreference = "Stop"
$scriptDir = if ($PSScriptRoot) { $PSScriptRoot } else { Split-Path -Parent $MyInvocation.MyCommand.Path }
# test01 안에서도, printmall 루트에서도 실행 가능
if (Test-Path (Join-Path $scriptDir "pom.xml")) {
  $backend = $scriptDir
  $frontend = Join-Path (Split-Path $scriptDir -Parent) "printmall-react"
} else {
  $backend = Join-Path $scriptDir "test01"
  $frontend = Join-Path $scriptDir "printmall-react"
}
$dev = Join-Path $env:USERPROFILE ".local\dev"

function Add-PathFront([string]$dir) {
  if ($dir -and (Test-Path $dir) -and ($env:Path -notlike "*$dir*")) {
    $env:Path = "$dir;$env:Path"
  }
}

$javaHomeCandidates = @(
  (Join-Path $dev "jdk-17"),
  $env:JAVA_HOME
) | Where-Object { $_ }
foreach ($jh in $javaHomeCandidates) {
  if (Test-Path (Join-Path $jh "bin\java.exe")) {
    $env:JAVA_HOME = $jh
    Add-PathFront (Join-Path $jh "bin")
    break
  }
}

Add-PathFront (Join-Path $dev "apache-maven-3.9.15\bin")
Add-PathFront (Join-Path $dev "node-22")
Add-PathFront (Join-Path $env:APPDATA "npm")
Add-PathFront "C:\Program Files\nodejs"

$env:MAVEN_OPTS = "-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8"
$env:JAVA_TOOL_OPTIONS = "-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8"

function Test-Listening([int]$port) {
  return [bool](netstat -ano 2>$null | Select-String ":$port\s+.*LISTENING")
}

function Stop-Port([int]$port) {
  $pids = @()
  netstat -ano 2>$null | Select-String ":$port\s+.*LISTENING" | ForEach-Object {
    if ($_.Line -match "\s(\d+)\s*$") { $pids += [int]$Matches[1] }
  }
  foreach ($procId in ($pids | Select-Object -Unique)) {
    if ($procId -gt 0) {
      Write-Host "  포트 $port PID $procId 종료"
      Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue
    }
  }
}

function Resolve-Cmd([string]$name, [string[]]$fallbacks = @()) {
  $cmd = Get-Command $name -ErrorAction SilentlyContinue
  if ($cmd) { return $cmd.Source }
  foreach ($fb in $fallbacks) {
    if (Test-Path $fb) { return $fb }
  }
  return $null
}

function Wait-SpringReady([int]$timeoutSec) {
  $url = "http://127.0.0.1:8082/api/auth/status"
  $deadline = (Get-Date).AddSeconds($timeoutSec)
  Write-Host "[대기] Spring 준비 확인 ($url, 최대 ${timeoutSec}s)..." -ForegroundColor Cyan
  $n = 0
  while ((Get-Date) -lt $deadline) {
    if (Test-Listening 8082) {
      try {
        $res = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
        if ($res.StatusCode -ge 200 -and $res.StatusCode -lt 500) {
          Write-Host ""
          Write-Host "[OK] Spring 응답 $($res.StatusCode)" -ForegroundColor Green
          return $true
        }
      } catch {
        # 포트는 열렸지만 아직 컨텍스트 로딩 중일 수 있음
      }
    }
    Start-Sleep -Seconds 2
    $n++
    if (($n % 5) -eq 0) {
      Write-Host "  ... 대기 중 ($([int]((Get-Date) - $deadline).TotalSeconds * -1)s 남음)"
    } else {
      Write-Host -NoNewline "."
    }
  }
  Write-Host ""
  return $false
}

if (-not (Test-Path $backend)) { throw "백엔드 없음: $backend" }
if (-not (Test-Path $frontend)) { throw "프론트 없음: $frontend" }

Write-Host ""
Write-Host "=== PrintMall 개발 서버 ===" -ForegroundColor Cyan
Write-Host "  백엔드 : $backend"
Write-Host "  프론트 : $frontend"
Write-Host ""

if ($KillPorts) {
  Write-Host "[준비] 포트 정리..."
  if (-not $FrontendOnly) { Stop-Port 8082 }
  if (-not $BackendOnly) { Stop-Port 5180 }
  Start-Sleep -Seconds 1
}

if (-not $FrontendOnly -and -not $SkipPgCheck) {
  $pgIsReady = Resolve-Cmd "pg_isready.exe" @(
    (Join-Path $dev "pgsql\bin\pg_isready.exe"),
    "C:\Program Files\PostgreSQL\16\bin\pg_isready.exe"
  )
  if ($pgIsReady) {
    & $pgIsReady -h 127.0.0.1 -p 5432 | Out-Null
    if ($LASTEXITCODE -ne 0) {
      Write-Host "[경고] PostgreSQL(5432) 응답 없음." -ForegroundColor Yellow
      $pgCtl = Resolve-Cmd "pg_ctl.exe" @(
        (Join-Path $dev "pgsql\bin\pg_ctl.exe"),
        "C:\Program Files\PostgreSQL\16\bin\pg_ctl.exe"
      )
      $pgdata = Join-Path $dev "pgdata"
      if ($pgCtl -and (Test-Path $pgdata)) {
        Write-Host "  로컬 pgdata 기동 시도..."
        & $pgCtl -D $pgdata -l (Join-Path $pgdata "server.log") -w start
      }
    } else {
      Write-Host "[OK] PostgreSQL 5432"
    }
  } else {
    Write-Host "[안내] pg_isready 없음 — DB 확인을 건너뜁니다." -ForegroundColor DarkYellow
  }

  $ensurePg = Join-Path $backend "scripts\ensure-postgres.ps1"
  if (Test-Path $ensurePg) {
    Write-Host "[준비] DB spring_boot_app 확인..."
    if (-not $env:PGPASSWORD) { $env:PGPASSWORD = "postgres" }
    try {
      $job = Start-Job -ScriptBlock {
        param($scriptPath, $pw)
        $env:PGPASSWORD = $pw
        & powershell -NoProfile -ExecutionPolicy Bypass -File $scriptPath
        exit $LASTEXITCODE
      } -ArgumentList $ensurePg, $env:PGPASSWORD
      $finished = Wait-Job $job -Timeout 20
      if (-not $finished) {
        Stop-Job $job -ErrorAction SilentlyContinue
        Remove-Job $job -Force -ErrorAction SilentlyContinue
        Write-Host "[경고] ensure-postgres 20초 타임아웃 — Spring 기동은 계속합니다." -ForegroundColor Yellow
      } else {
        $out = Receive-Job $job
        if ($out) { $out | ForEach-Object { Write-Host $_ } }
        $code = if ($null -ne $job.ChildJobs[0].JobStateInfo) { 0 } else { 0 }
        if ($job.State -ne "Completed") {
          Write-Host "[경고] ensure-postgres 상태=$($job.State). Spring 기동은 계속합니다." -ForegroundColor Yellow
        }
        Remove-Job $job -Force -ErrorAction SilentlyContinue
      }
    } catch {
      Write-Host "[경고] ensure-postgres 예외: $($_.Exception.Message)" -ForegroundColor Yellow
    }
  }
}

$mvn = Resolve-Cmd "mvn.cmd" @(
  (Join-Path $dev "apache-maven-3.9.15\bin\mvn.cmd")
)
$pnpm = Resolve-Cmd "pnpm.cmd" @(
  (Join-Path $env:APPDATA "npm\pnpm.cmd")
)
$npm = Resolve-Cmd "npm.cmd" @(
  "C:\Program Files\nodejs\npm.cmd"
)

$springReady = $false

if (-not $FrontendOnly) {
  if (-not $mvn) { throw "mvn 을 찾지 못했습니다. Maven PATH 또는 $dev\apache-maven-3.9.15 를 확인하세요." }

  if (Test-Listening 8082) {
    Write-Host "[안내] 8082 이미 LISTENING — Spring 창은 새로 띄우지 않습니다." -ForegroundColor Yellow
  } else {
    Write-Host "[시작] Spring Boot → http://127.0.0.1:8082/" -ForegroundColor Green
    $springCmd = @"
`$Host.UI.RawUI.WindowTitle = 'PrintMall Spring :8082'
Set-Location '$backend'
`$env:JAVA_HOME = '$($env:JAVA_HOME)'
`$env:Path = '$($env:Path)'
`$env:MAVEN_OPTS = '$($env:MAVEN_OPTS)'
`$env:JAVA_TOOL_OPTIONS = '$($env:JAVA_TOOL_OPTIONS)'
Write-Host 'Spring Boot 시작 중... (Vite는 API 준비 후 자동 기동)'
& '$mvn' spring-boot:run -DskipTests "-Dspring-boot.run.jvmArguments=-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8"
Write-Host '종료됨. 아무 키나 누르세요.'
pause
"@
    Start-Process powershell -ArgumentList @("-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", $springCmd)
  }

  $springReady = Wait-SpringReady -timeoutSec $SpringWaitSec
  if (-not $springReady) {
    Write-Host "[오류] Spring이 ${SpringWaitSec}초 안에 준비되지 않았습니다." -ForegroundColor Red
    Write-Host "  'PrintMall Spring :8082' 창 로그를 확인하세요. Vite는 기동하지 않습니다." -ForegroundColor Red
    if (-not $BackendOnly) {
      Write-Host "  Spring만 먼저 살린 뒤: .\start-dev.ps1 -FrontendOnly" -ForegroundColor Yellow
      exit 1
    }
  }
} else {
  $springReady = $true
}

if (-not $BackendOnly) {
  if (-not $pnpm -and -not $npm) {
    throw "pnpm/npm 을 찾지 못했습니다. Node.js 또는 pnpm 설치 후 새 터미널에서 다시 실행하세요."
  }

  if (-not $FrontendOnly -and -not $springReady) {
    exit 1
  }

  if (Test-Listening 5180) {
    Write-Host "[안내] 5180 이미 LISTENING — Vite 창은 새로 띄우지 않습니다." -ForegroundColor Yellow
  } else {
    Write-Host "[시작] Vite → http://127.0.0.1:5180/  (API 준비됨)" -ForegroundColor Green
    if ($pnpm) {
      $viteRunLine = "& '$pnpm' dev"
    } else {
      $viteRunLine = "& '$npm' run dev"
    }
    $viteCmd = @"
`$Host.UI.RawUI.WindowTitle = 'PrintMall Vite :5180'
Set-Location '$frontend'
`$env:Path = '$($env:Path)'
Write-Host 'Vite 시작 중... (Spring :8082 준비 완료 후)'
$viteRunLine
Write-Host '종료됨. 아무 키나 누르세요.'
pause
"@
    Start-Process powershell -ArgumentList @("-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", $viteCmd)

    # Vite listen 대기 (짧게)
    $viteDeadline = (Get-Date).AddSeconds(45)
    while ((Get-Date) -lt $viteDeadline -and -not (Test-Listening 5180)) {
      Start-Sleep -Seconds 1
    }
  }

  if ($OpenBrowser -and (Test-Listening 5180)) {
    Start-Process "http://127.0.0.1:5180/"
  }
}

Write-Host ""
Write-Host "접속:" -ForegroundColor Cyan
if (-not $BackendOnly) { Write-Host "  UI      http://127.0.0.1:5180/" }
if (-not $FrontendOnly) { Write-Host "  API     http://127.0.0.1:8082/" }
Write-Host "  로그인  admin / admin123"
Write-Host ""
Write-Host "옵션: -BackendOnly | -FrontendOnly | -KillPorts | -SkipPgCheck | -OpenBrowser | -SpringWaitSec 240"
Write-Host "각 서버는 별도 창에서 실행됩니다. 창을 닫으면 해당 서버가 종료됩니다."
