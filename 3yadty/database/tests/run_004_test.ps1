$ErrorActionPreference = 'Stop'
$bin = 'C:\Program Files\PostgreSQL\18\bin'
$db = Split-Path $PSScriptRoot
$tmp = Join-Path $env:TEMP "pg004_$(Get-Random)"
$port = 55439
$csv = "$env:USERPROFILE\Downloads\Supabase Snippet Untitled query.csv"
& "$bin\initdb.exe" -D $tmp -U postgres -A trust -E UTF8 | Out-Null
Start-Process "$bin\pg_ctl.exe" -ArgumentList "-D `"$tmp`" -o `"-p $port`" -l `"$tmp\log.txt`" -w start" -WindowStyle Hidden -PassThru | ForEach-Object { Start-Process "$bin\pg_ctl.exe" -ArgumentList "-D `"$tmp`" -o `"-p $port`" -l `"$tmp\log.txt`" -w start" -WindowStyle Hidden -Wait.WaitForExit() }
function Run($file) {
  cmd /c "`"$bin\psql.exe`" -q -X -v ON_ERROR_STOP=1 -h localhost -p $port -U postgres -d postgres -f `"$file`" 2>&1"
  if ($LASTEXITCODE -ne 0) { throw "FAILED $file" }
}
try {
  $env:PGCLIENTENCODING = 'UTF8'
  Run "$PSScriptRoot\004_stubs.sql"
  $defs = Import-Csv -Encoding UTF8 $csv | Where-Object { $_.section -eq '07_booking_rpc' -and $_.object_name -in 'change_booking_status','booking_queue_info' } |
    ForEach-Object { ($_.details_json | ConvertFrom-Json).definition + ';' }
  [IO.File]::WriteAllLines("$tmp\orig.sql", [string[]]$defs)
  Run "$tmp\orig.sql"
  foreach ($f in '001_patient_booking_v2.sql','002_clinic_schedule.sql','003_patient_week.sql','004_live_queue.sql') { Run "$db\$f" }
  Run "$PSScriptRoot\004_test.sql"
  Run "$PSScriptRoot\004_race_setup.sql"
  $a = Start-Process "$bin\psql.exe" -ArgumentList "-q -X -h localhost -p $port -U postgres -d postgres -f `"$PSScriptRoot\004_race_a.sql`"" -WindowStyle Hidden -PassThru
  Start-Sleep -Seconds 1
  Run "$PSScriptRoot\004_race_b.sql"
  $a.WaitForExit()
  Run "$PSScriptRoot\004_race_check.sql"
  Run "$db\004_rollback.sql"; "ROLLBACK OK"
  Run "$db\004_live_queue.sql"; "REAPPLY OK"
} finally {
  cmd /c "`"$bin\pg_ctl.exe`" -D `"$tmp`" -m immediate stop >nul 2>&1"
  Remove-Item -Recurse -Force $tmp
}
