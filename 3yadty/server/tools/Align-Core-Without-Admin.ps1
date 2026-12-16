$ErrorActionPreference = 'Stop'
$root = 'D:\Android labs\3yadty\Server'
$nl = [Environment]::NewLine
$backup = Join-Path $root ('tools\backup_before_ui_alignment_' + (Get-Date -Format 'yyyyMMdd_HHmmss'))
New-Item -ItemType Directory -Path $backup -Force | Out-Null
$targets = @('ClinicPlatform.API\Program.cs','ClinicPlatform.API\Controllers\AuthController.cs','ClinicPlatform.API\Controllers\SubscriptionsController.cs','ClinicPlatform.API\Controllers\DoctorApprovalsController.cs','ClinicPlatform.API\Security\SupabaseAppMetadataClaimsTransformation.cs','ClinicPlatform.Application\DTOs\AuthDtos.cs','ClinicPlatform.Application\Features\Auth\IAuthService.cs','ClinicPlatform.Domain\Entities\Doctor.cs','ClinicPlatform.Infrastructure\Persistence\ClinicPlatformDbContext.cs','ClinicPlatform.Infrastructure\Services\SupabaseAuthService.cs')
foreach ($rel in $targets) { $src=Join-Path $root $rel; if(Test-Path $src){$dest=Join-Path $backup $rel; New-Item -ItemType Directory -Path (Split-Path $dest) -Force|Out-Null; Copy-Item $src $dest -Force} }
$p=Join-Path $root 'ClinicPlatform.API\Program.cs'; $s=[IO.File]::ReadAllText($p)
$s=$s.Replace('using Microsoft.AspNetCore.Authentication;'+$nl,'').Replace('using ClinicPlatform.API.Security;'+$nl,'')
$s=$s.Replace('builder.Services.AddTransient<IClaimsTransformation, SupabaseAppMetadataClaimsTransformation>();'+$nl,'')
$s=$s.Replace('    options.AddPolicy("AdminOnly", p => p.RequireAuthenticatedUser().RequireClaim("app_role", "admin"));'+$nl,'')
$s=$s.Replace('Doctor accounts remain pending until an administrator approves them.','Your doctor account is ready to use.')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.Application\DTOs\AuthDtos.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'public sealed record DoctorApprovalStatusResponse\([^\r\n]*\);' + $nl,'')
$s=[regex]::Replace($s,'public sealed record RegisterResponse\([^\r\n]*\);','public sealed record RegisterResponse(string UserId, string AccountType, bool EmailConfirmationRequired);')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.Application\Features\Auth\IAuthService.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'\s*Task<DoctorApprovalStatusResponse> GetDoctorApprovalStatusAsync\([^;]*;'+$nl,'')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.API\Controllers\AuthController.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'\s*\[HttpGet\("doctor-approval-status"\)\]\s*public async Task<IActionResult> DoctorApprovalStatus\(CancellationToken ct\)\s*=> Ok\(await service\.GetDoctorApprovalStatusAsync\(UserId\(\),\s*ct\)\);'+$nl,'')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.API\Controllers\SubscriptionsController.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'using Microsoft\.AspNetCore\.Authorization;'+$nl,'')
$s=[regex]::Replace($s,'\s*\[Authorize\(Policy = "AdminOnly"\), HttpPost\("plans"\)\][^\r\n]*'+$nl,'')
$s=[regex]::Replace($s,'\s*\[Authorize\(Policy = "AdminOnly"\), HttpPut\("plans/\{planId:guid\}"\)\][^\r\n]*'+$nl,'')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.Domain\Entities\Doctor.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'\s*public string ApprovalStatus \{ get; set; \} = "Pending";'+$nl,'')
$s=[regex]::Replace($s,'\s*public string\? RejectionReason \{ get; set; \}'+$nl,'')
$s=$s.Replace('public bool IsActive { get; set; } = false;','public bool IsActive { get; set; } = true;')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.Infrastructure\Persistence\ClinicPlatformDbContext.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'\s*b\.Entity<Doctor>\(\)\.Property\(x => x\.ApprovalStatus\)\.HasMaxLength\(20\)\.IsRequired\(\);'+$nl,'')
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$p=Join-Path $root 'ClinicPlatform.Infrastructure\Services\SupabaseAuthService.cs'; $s=[IO.File]::ReadAllText($p)
$s=[regex]::Replace($s,'\s*\[property:JsonPropertyName\("app_metadata"\)\] JsonElement AppMetadata','')
$s=[regex]::Replace($s,'\s*private static bool IsAdmin\(AuthUser user\) =>.*?;\s*'+$nl+$nl,'',[Text.RegularExpressions.RegexOptions]::Singleline)
$method='private async Task<string> ResolveAccountTypeAsync(AuthUser user, CancellationToken ct)'+$nl+'    {'+$nl+'        if (await db.Patients.AnyAsync(x => x.AuthUserId == user.Id, ct)) return "Patient";'+$nl+'        if (await db.Doctors.AnyAsync(x => x.AuthUserId == user.Id, ct)) return "Doctor";'+$nl+'        throw new UnauthorizedAccessException("No application profile is provisioned for this account.");'+$nl+'    }'
$s=[regex]::Replace($s,'private async Task<string> ResolveAccountTypeAsync\(AuthUser user, CancellationToken ct\)\s*\{.*?'+[regex]::Escape($nl)+'    \}',$method,[Text.RegularExpressions.RegexOptions]::Singleline)
$s=$s.Replace('IsActive = false, ApprovalStatus = "Pending"','IsActive = true')
$s=$s.Replace('return new RegisterResponse(authUserId, isPatient ? "Patient" : "Doctor",'+$nl+'            needsConfirmation, isDoctor ? "Pending" : null);','return new RegisterResponse(authUserId, isPatient ? "Patient" : "Doctor", needsConfirmation);')
$s=[regex]::Replace($s,'\s*if \(IsAdmin\(user\)\)\s*return new\(userId, user\.Email \?\? "", "Administrator", "Admin", null\);'+$nl,'')
$s=[regex]::Replace($s,'\s*public async Task<DoctorApprovalStatusResponse> GetDoctorApprovalStatusAsync\(string userId, CancellationToken ct\)\s*\{.*?'+[regex]::Escape($nl)+'    \}'+$nl,'',[Text.RegularExpressions.RegexOptions]::Singleline)
[IO.File]::WriteAllText($p,$s,[Text.UTF8Encoding]::new($false))
$svc=Join-Path $root 'ClinicPlatform.Infrastructure\Services'
Get-ChildItem $svc -Filter '*.cs' -File | ForEach-Object { $s=[IO.File]::ReadAllText($_.FullName); $s2=[regex]::Replace($s,'\s*&&\s*\w+\.ApprovalStatus\s*==\s*"Approved"',''); if($s2 -ne $s){[IO.File]::WriteAllText($_.FullName,$s2,[Text.UTF8Encoding]::new($false))} }
Remove-Item (Join-Path $root 'ClinicPlatform.API\Controllers\DoctorApprovalsController.cs') -Force
Remove-Item (Join-Path $root 'ClinicPlatform.API\Security\SupabaseAppMetadataClaimsTransformation.cs') -Force
$rls=[IO.File]::ReadAllText((Join-Path $root 'database\004_approved_doctor_rls.sql'))
$rls=$rls.Replace(' and d."ApprovalStatus"=''Approved''','')
$rls=$rls.Replace(' and "ApprovalStatus"=''Approved''','')
$rls=$rls.Replace('pending/rejected doctors cannot use doctor-owned RLS policies','doctor-owned RLS policies are restricted to active doctor accounts')
$prefix='-- Remove the retired Admin approval workflow. Doctors become active at registration.'+$nl+'-- Keep RLS ownership checks and IsActive as an account-level safety switch.'+$nl
$tail=$nl+'alter table public."Doctors" alter column "IsActive" set default true;'+$nl+'update public."Doctors" set "IsActive" = true;'+$nl+'alter table public."Doctors" drop constraint if exists "CK_Doctors_ApprovalStatus";'+$nl+'alter table public."Doctors" drop column if exists "ApprovalStatus";'+$nl+'alter table public."Doctors" drop column if exists "RejectionReason";'+$nl
[IO.File]::WriteAllText((Join-Path $root 'database\005_remove_admin_approval.sql'),($prefix+$rls+$tail),[Text.UTF8Encoding]::new($false))
Write-Output "Edits applied. Backup: $backup"
