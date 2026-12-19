param(
    [string]$EnvPath = "",
    [string]$Serial = ""
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($EnvPath)) {
    $EnvPath = Join-Path (Split-Path -Parent $PSScriptRoot) ".env"
}

if (-not (Test-Path -LiteralPath $EnvPath -PathType Leaf)) {
    throw "Env file not found: $EnvPath"
}

$key = $null
foreach ($line in [System.IO.File]::ReadAllLines($EnvPath)) {
    $trimmed = $line.Trim()
    if ($trimmed.Length -eq 0 -or $trimmed.StartsWith("#")) { continue }
    if ($trimmed -match "^STEAMGRIDDB_API_KEY\s*=\s*(.*)$") {
        $val = $Matches[1].Trim()
        if (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'"))) {
            $val = $val.Substring(1, $val.Length - 2).Trim()
        }
        $key = $val
        break
    }
}

if ([string]::IsNullOrWhiteSpace($key)) {
    throw "STEAMGRIDDB_API_KEY is missing or empty in $EnvPath"
}

$adb = Get-Command adb -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source
if (-not $adb) {
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path -LiteralPath $sdkAdb -PathType Leaf) {
        $adb = $sdkAdb
    } else {
        throw "adb not found on PATH or at $sdkAdb"
    }
}

$adbArgs = @()
if (-not [string]::IsNullOrWhiteSpace($Serial)) {
    $adbArgs += "-s"
    $adbArgs += $Serial
}

$remoteDir = "/sdcard/Android/data/com.crispy.launcher/files"
$remoteFile = "$remoteDir/steamgriddb.key"
$tmpFile = [System.IO.Path]::GetTempFileName()

try {
    [System.IO.File]::WriteAllText($tmpFile, $key, (New-Object System.Text.UTF8Encoding($false)))
    & $adb @adbArgs shell "mkdir -p $remoteDir" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to create app external files directory on device."
    }
    & $adb @adbArgs push $tmpFile $remoteFile | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to push SteamGridDB key handoff file to device."
    }
    Write-Output "Staged SteamGridDB key handoff file on device. Launch CrispyLauncher to import and delete it."
} finally {
    if (Test-Path -LiteralPath $tmpFile) {
        Remove-Item -LiteralPath $tmpFile -Force -ErrorAction SilentlyContinue
    }
    $key = $null
}
