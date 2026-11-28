# PostgreSQL 로컬 기동·DB 생성 확인 (Windows)
# 사용: powershell -ExecutionPolicy Bypass -File scripts\ensure-postgres.ps1
$ErrorActionPreference = "Stop"
$dev = Join-Path $env:USERPROFILE ".local\dev"
$pgbin = Join-Path $dev "pgsql\bin"
$pgdata = Join-Path $dev "pgdata"
$dbName = "spring_boot_app"
$pgHost = "127.0.0.1"
$port = "5432"
$user = "postgres"
# 비밀번호 프롬프트로 스크립트가 멈추지 않도록 (로컬 개발 기본값)
if (-not $env:PGPASSWORD) { $env:PGPASSWORD = "postgres" }

if (-not (Test-Path (Join-Path $pgbin "psql.exe"))) {
    Write-Error "psql 없음: $pgbin"
}
$env:Path = "$pgbin;$env:Path"

& "$pgbin\pg_isready.exe" -h $pgHost -p $port | Out-Null
if ($LASTEXITCODE -ne 0) {
    if (-not (Test-Path $pgdata)) {
        Write-Error "PostgreSQL 데이터 디렉터리 없음: $pgdata"
    }
    Write-Host "PostgreSQL 기동 중..."
    & "$pgbin\pg_ctl.exe" -D $pgdata -l (Join-Path $pgdata "server.log") -w start
    if ($LASTEXITCODE -ne 0) { throw "PostgreSQL 기동 실패" }
}

# -w: 비밀번호 프롬프트 없이 실패 (대화형 대기 방지)
$exists = & "$pgbin\psql.exe" -w -h $pgHost -p $port -U $user -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='$dbName';"
if ($LASTEXITCODE -ne 0) {
    throw "psql 접속 실패 (PGPASSWORD / 사용자 확인). host=${pgHost} user=$user"
}
if (-not $exists) {
    Write-Host "CREATE DATABASE $dbName"
    & "$pgbin\psql.exe" -w -h $pgHost -p $port -U $user -d postgres -c "CREATE DATABASE $dbName ENCODING 'UTF8';"
}

Write-Host "PostgreSQL OK — ${pgHost}:$port/$dbName"
exit 0
