[CmdletBinding()]
param(
    [string]$Serial,
    [string]$OutputRoot = "",
    [string]$RunLabel = "voice-validation",
    [string]$BuildCommit = "",
    [string]$ApkPath = ""
)

$ErrorActionPreference = "Stop"
if ([string]::IsNullOrWhiteSpace($OutputRoot)) {
    $OutputRoot = Join-Path $PSScriptRoot "..\voice-device-results"
}
$Package = "com.svanamsofts.kiranichiti"

function Invoke-AdbText {
    param([string[]]$Arguments)
    $lines = & $script:AdbPath @Arguments 2>&1
    $code = $LASTEXITCODE
    [pscustomobject]@{
        ExitCode = $code
        Text = (($lines | ForEach-Object { "$_" }) -join [Environment]::NewLine)
    }
}

function Save-AdbCapture {
    param([string]$Name, [string[]]$Arguments)
    $result = Invoke-AdbText -Arguments (@("-s", $script:Serial) + $Arguments)
    $result.Text | Set-Content -LiteralPath (Join-Path $script:RunDirectory "$Name.txt") -Encoding UTF8
    return [pscustomobject]@{ file = "$Name.txt"; exitCode = $result.ExitCode }
}

function Get-DeviceSnapshot {
    param([string]$Prefix)
    $captures = @{}
    $commands = @{
        "device" = @("shell", "getprop")
        "package" = @("shell", "dumpsys", "package", $Package)
        "memory" = @("shell", "dumpsys", "meminfo", $Package)
        "storage" = @("shell", "df", "/data")
        "battery" = @("shell", "dumpsys", "battery")
        "thermal" = @("shell", "dumpsys", "thermalservice")
        "airplane" = @("shell", "settings", "get", "global", "airplane_mode_on")
        "wifi" = @("shell", "settings", "get", "global", "wifi_on")
        "mobile_data" = @("shell", "settings", "get", "global", "mobile_data")
        "connectivity" = @("shell", "dumpsys", "connectivity")
        "top" = @("shell", "top", "-b", "-n", "1")
    }
    foreach ($name in $commands.Keys) {
        $capture = Save-AdbCapture -Name "$Prefix-$name" -Arguments $commands[$name]
        $captures[$name] = $capture
    }
    $captures["hindi_model_files"] = Save-AdbCapture -Name "$Prefix-hindi-model-files" -Arguments @(
        "shell", "run-as", $Package, "ls",
        "files/offline-speech/hindi-small-0.22/am/final.mdl",
        "files/offline-speech/hindi-small-0.22/conf/model.conf",
        "files/offline-speech/hindi-small-0.22/graph/HCLr.fst",
        "files/offline-speech/hindi-small-0.22/graph/Gr.fst"
    )
    $captures["kannada_model_hashes"] = Save-AdbCapture -Name "$Prefix-kannada-model-hashes" -Arguments @(
        "shell", "run-as", $Package, "sha256sum",
        "files/offline-speech/indicconformer-kn/model.int8.onnx",
        "files/offline-speech/indicconformer-kn/tokens.txt"
    )
    return $captures
}

$adb = Get-Command "adb" -ErrorAction SilentlyContinue
if (-not $adb) { throw "ADB was not found. Install Android SDK platform-tools and add adb.exe to PATH." }
$script:AdbPath = $adb.Source
$deviceList = Invoke-AdbText -Arguments @("devices", "-l")
if ($deviceList.ExitCode -ne 0) { throw "adb devices failed: $($deviceList.Text)" }

$connected = @()
foreach ($line in ($deviceList.Text -split '\r?\n')) {
    if ($line -match "^\s*(\S+)\s+device(?:\s|$)") { $connected += $Matches[1] }
}
if ($Serial) {
    if ($Serial -notin $connected) { throw "Requested device '$Serial' is not in the adb device state 'device'. Check USB debugging and authorization." }
} elseif ($connected.Count -eq 1) {
    $Serial = $connected[0]
} elseif ($connected.Count -eq 0) {
    throw "No authorized Android device found. Connect a phone, enable USB debugging and accept its authorization prompt."
} else {
    throw "More than one device is connected. Rerun with -Serial <adb-serial>."
}

$state = Invoke-AdbText -Arguments @("-s", $Serial, "get-state")
if ($state.ExitCode -ne 0 -or $state.Text.Trim() -ne "device") { throw "Selected device is not ready: $($state.Text)" }
$installed = Invoke-AdbText -Arguments @("-s", $Serial, "shell", "pm", "path", $Package)
if ($installed.ExitCode -ne 0 -or -not $installed.Text.Contains("package:")) {
    throw "KUBERR KIRANA ($Package) is not installed on $Serial. Install the APK you intend to test first."
}

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$safeLabel = ($RunLabel -replace "[^A-Za-z0-9._-]", "-")
$script:RunDirectory = [IO.Path]::GetFullPath((Join-Path $OutputRoot "$stamp-$safeLabel"))
New-Item -ItemType Directory -Path $script:RunDirectory -Force | Out-Null

$apkHash = ""
if ($ApkPath) {
    if (-not (Test-Path -LiteralPath $ApkPath -PathType Leaf)) { throw "APK path does not exist: $ApkPath" }
    $apkHash = (Get-FileHash -LiteralPath $ApkPath -Algorithm SHA256).Hash.ToLowerInvariant()
}

$start = Get-Date
$startCaptures = Get-DeviceSnapshot -Prefix "start"
$metadata = [ordered]@{
    runId = "$stamp-$safeLabel"
    runLabel = $RunLabel
    capturedAtLocal = $start.ToString("o")
    adbSerial = $Serial
    packageName = $Package
    buildCommit = $BuildCommit
    apkPathProvided = [bool]$ApkPath
    apkSha256 = $apkHash
    networkReminder = "Disable Wi-Fi and mobile data manually before testing; inspect start-airplane, start-wifi and start-mobile_data captures."
    privacy = "No audio, microphone recordings, transcripts, customer data or bill data are collected by this script."
    startCaptures = $startCaptures
}
$metadata | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $script:RunDirectory "run.json") -Encoding UTF8

$csvHeader = "attempt_id,speaker_id,consent_confirmed,phrase_id,reference_transcript,actual_transcript,recognizer,display_language,environment,repeat,parser_result,item,quantity,unit,rate_basis,expected_amount_paise,actual_amount_paise,latency_ms,safety_result,error_category,notes"
$csvHeader | Set-Content -LiteralPath (Join-Path $script:RunDirectory "attempts.csv") -Encoding UTF8

Write-Host ""
Write-Host "Device: $Serial | App: $Package"
Write-Host "Local results: $script:RunDirectory"
Write-Host "Start snapshot saved. Disable Wi-Fi and mobile data, then verify the saved settings in the start-* files."
Write-Host "Perform one planned validation cell now (one recognizer + one display language). Do not record customer data."
[void](Read-Host "When this test cell is complete, press Enter to capture the end snapshot")

$end = Get-Date
$endCaptures = Get-DeviceSnapshot -Prefix "end"
$metadata["endCapturedAtLocal"] = $end.ToString("o")
$metadata["durationMinutes"] = [math]::Round(($end - $start).TotalMinutes, 2)
$metadata["endCaptures"] = $endCaptures
$metadata | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $script:RunDirectory "run.json") -Encoding UTF8

Write-Host ""
Write-Host "Session evidence saved locally: $script:RunDirectory"
Write-Host "Fill attempts.csv with de-identified results. Do not commit audio, transcripts containing personal data, or customer information."
Write-Host "Review start/end memory, battery, thermal, connectivity and model integrity text files before marking the cell PASS or FAIL."
