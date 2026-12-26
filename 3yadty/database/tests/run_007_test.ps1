$ErrorActionPreference = 'Stop'
$bin = 'C:\Program Files\PostgreSQL\18\bin'
$db = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$root = Join-Path $db 'database'
$tmp = Join-Path $env:TEMP "pg007_$(Get-Random)"
$port = 55440
cmd /c "`"$bin\initdb.exe`" -D `"$tmp`" -U postgres -A trust -E UTF8 >nul 2>&1"
if ($LASTEXITCODE -ne 0) { throw "initdb failed" }
$pg = Start-Process "$bin\postgres.exe" -ArgumentList "-D `"$tmp`" -p $port" -WindowStyle Hidden -PassThru `
  -RedirectStandardOutput "$tmp\out.txt" -RedirectStandardError "$tmp\log.txt"
$ready = $false
for ($i = 0; $i -lt 50; $i++) {
  & "$bin\pg_isready.exe" -h localhost -p $port -q
  if ($LASTEXITCODE -eq 0) { $ready = $true; break }
  Start-Sleep -Milliseconds 200
}
if (-not $ready) { throw "postgres did not start: $(Get-Content "$tmp\log.txt" -Raw)" }
function Run($file, $label = $file) {
  $out = cmd /c "`"$bin\psql.exe`" -X -v ON_ERROR_STOP=1 -h localhost -p $port -U postgres -d postgres -f `"$file`" 2>&1"
  if ($LASTEXITCODE -ne 0) {
    $out | Out-Host
    throw "FAILED $label"
  }
  return $out
}
try {
  $env:PGCLIENTENCODING = 'UTF8'
  Run "$PSScriptRoot\007_stubs.sql" '007_stubs' | Out-Null
  foreach ($f in '001_patient_booking_v2.sql','002_clinic_schedule.sql','003_patient_week.sql','004_live_queue.sql','005_live_queue.sql','007_booking_consistency.sql') {
    Run (Join-Path $root $f) $f | Out-Null
  }
  $out = Run "$PSScriptRoot\007_test.sql" '007_test'
  $out | Where-Object { $_ -match 'PASS|ERROR|FATAL' } | Out-Host
  "007 TEST OK"
  $rb = Run (Join-Path $root '007_rollback.sql') '007_rollback'
  $rb | Out-Host
  "007 ROLLBACK OK"
  $re = Run (Join-Path $root '007_booking_consistency.sql') '007_reapply'
  $re | Out-Host
  "007 REAPPLY OK"
} finally {
  Stop-Process -Id $pg.Id -Force -ErrorAction SilentlyContinue
  Start-Sleep -Milliseconds 300
  Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
