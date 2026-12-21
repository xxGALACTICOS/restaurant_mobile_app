$ErrorActionPreference = "Stop"

$adminEmail = "www.hema881968.com@gmail.com"
$apiBase = "http://127.0.0.1:5180"
$apiProject = Join-Path $PSScriptRoot "..\ClinicPlatform.API\ClinicPlatform.API.csproj"

# Read local User Secrets without displaying their values.
$secretLines = & dotnet user-secrets list --project $apiProject
$secrets = @{}
foreach ($line in $secretLines) {
    if ($line -match '^([^=]+?)\s*=\s*(.*)$') {
        $secrets[$matches[1].Trim()] = $matches[2].Trim()
    }
}

$supabaseUrl = $secrets["Supabase:Url"]
$publishableKey = $secrets["Supabase:PublishableKey"]
if ([string]::IsNullOrWhiteSpace($supabaseUrl) -or [string]::IsNullOrWhiteSpace($publishableKey)) {
    throw "Supabase URL or Publishable Key is missing from local User Secrets."
}

$securePassword = Read-Host "Enter the Admin password (input is hidden)" -AsSecureString
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
$accessToken = $null
$password = $null

try {
    $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    $loginBody = @{ email = $adminEmail; password = $password } | ConvertTo-Json -Compress
    $session = Invoke-RestMethod -Method Post -Uri "$($supabaseUrl.TrimEnd('/'))/auth/v1/token?grant_type=password" -Headers @{ apikey = $publishableKey } -ContentType "application/json" -Body $loginBody
    $accessToken = $session.access_token
    if ([string]::IsNullOrWhiteSpace($accessToken)) { throw "Supabase did not return an access token." }

    # Decode only to inspect claims. The API still performs cryptographic JWT validation.
    $payloadPart = $accessToken.Split('.')[1].Replace('-', '+').Replace('_', '/')
    switch ($payloadPart.Length % 4) { 2 { $payloadPart += '==' } 3 { $payloadPart += '=' } }
    $jwtPayload = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($payloadPart)) | ConvertFrom-Json
    $jwtRole = $jwtPayload.app_metadata.app_role
    Write-Host "JWT app_metadata.app_role: $jwtRole"

    $headers = @{ Authorization = "Bearer $accessToken" }
    $me = Invoke-RestMethod -Method Get -Uri "$apiBase/api/auth/me" -Headers $headers
    Write-Host "API /api/auth/me account type: $($me.accountType)"

    $pending = Invoke-RestMethod -Method Get -Uri "$apiBase/api/admin/doctors/pending" -Headers $headers
    Write-Host "Admin pending-doctors endpoint: SUCCESS (HTTP 200)"
    Write-Host "Pending doctor count: $(@($pending).Count)"

    if ($jwtRole -ne "admin" -or $me.accountType -ne "Admin") {
        throw "Admin identity did not match the expected trusted app_metadata role."
    }
    Write-Host "ADMIN AUTHENTICATION AND AUTHORIZATION: PASSED" -ForegroundColor Green
}
finally {
    if ($bstr -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
    $password = $null
    $loginBody = $null
    $accessToken = $null
    $session = $null
    $securePassword.Dispose()
}
