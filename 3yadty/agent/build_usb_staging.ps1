# Run from PowerShell when a new USB staging APK is needed.
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    & .\.venv\Scripts\python.exe usb_staging.py --prepare
    if ($LASTEXITCODE -ne 0) { throw 'Local HTTPS setup failed' }
    $ca = [Convert]::ToBase64String([IO.File]::ReadAllBytes("$PSScriptRoot\.data\usb-staging\ca.pem"))
    $define = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes("USB_STAGING_CA=$ca"))
    Set-Location ..\mobile
    & .\gradlew.bat :app:assembleDebug -PusbStaging=true "-Pdart-defines=$define" --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Debug build failed' }
    $package = (Get-Content app\build\outputs\apk\debug\output-metadata.json -Raw | ConvertFrom-Json).applicationId
    if ($package -ne 'com.example.myapplication.staging') { throw 'Unexpected app ID' }
    Get-ChildItem app\build\outputs\apk\debug\*.apk | Select-Object -ExpandProperty FullName
} finally {
    Pop-Location
}
