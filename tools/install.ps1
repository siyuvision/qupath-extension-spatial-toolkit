<#
Install the built Spatial Toolkit jar into QuPath 0.7 in one go.

  1. Wait until QuPath has been closed (never kills it: it may hold unsaved data).
  2. Move every other Toolkit version out of extensions\ into extension-backups\.
  3. Run tools\install.py (verifies the jar, backs up a same-version jar, copies).
  4. Check the installed jar matches the build, then start QuPath again.

Usage (from anywhere):
  powershell -ExecutionPolicy Bypass -File tools\install.ps1
  powershell -ExecutionPolicy Bypass -File tools\install.ps1 -NoStart -TimeoutMinutes 5
#>
param(
    [int]$TimeoutMinutes = 30,
    [switch]$NoStart
)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$qupathDir = Join-Path $env:USERPROFILE 'QuPath\v0.7'
$extDir = Join-Path $qupathDir 'extensions'
$backupDir = Join-Path $qupathDir 'extension-backups'

$version = [regex]::Match((Get-Content (Join-Path $root 'build.gradle.kts') -Raw), 'version\s*=\s*"([^"]+)"').Groups[1].Value
if (-not $version) { throw 'Could not read the version from build.gradle.kts' }
$built = Join-Path $root "build\libs\qupath-extension-spatial-toolkit-$version-all.jar"
$target = "qupath-extension-spatial-toolkit-$version.jar"
if (-not (Test-Path $built)) { throw "No jar built for $version yet: $built" }
Write-Host "Installing Spatial Toolkit $version"

# 1. Wait for QuPath to close
$exe = $null
$deadline = (Get-Date).AddMinutes($TimeoutMinutes)
$told = $false
while ($true) {
    $running = @(Get-Process | Where-Object { $_.ProcessName -like 'QuPath*' })
    if ($running.Count -eq 0) { break }
    if (-not $exe) { $exe = ($running | Where-Object { $_.Path } | Select-Object -First 1).Path }
    if (-not $told) {
        Write-Host 'QuPath is running. Close it yourself (save or discard your changes when it asks); waiting...'
        $told = $true
    }
    if ((Get-Date) -gt $deadline) { throw "QuPath was still open after $TimeoutMinutes minutes; nothing was changed." }
    Start-Sleep -Seconds 2
}
Start-Sleep -Seconds 2   # let the JVM release its file handles
Write-Host 'QuPath is closed.'

# 2. Move other Toolkit versions out of extensions
New-Item -ItemType Directory -Force $backupDir | Out-Null
Get-ChildItem $extDir -Filter 'qupath-extension-spatial-toolkit-*.jar' | Where-Object { $_.Name -ne $target } | ForEach-Object {
    $dest = Join-Path $backupDir $_.Name
    if (Test-Path $dest) {
        $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
        $dest = Join-Path $backupDir ($_.BaseName + ".$stamp.jar")
    }
    Move-Item $_.FullName $dest
    Write-Host "Moved $($_.Name) -> $dest"
}

# 3. Install
& python (Join-Path $PSScriptRoot 'install.py')
if ($LASTEXITCODE -ne 0) { throw "install.py failed with exit code $LASTEXITCODE" }

# 4. Verify and restart
$installed = Join-Path $extDir $target
if ((Get-FileHash $installed).Hash -ne (Get-FileHash $built).Hash) { throw 'Installed jar differs from the build.' }
$left = @(Get-ChildItem $extDir -Filter 'qupath-extension-spatial-toolkit-*.jar')
Write-Host "Toolkit jars in extensions: $($left.Name -join ', ')"

if (-not $NoStart) {
    if (-not $exe) { $exe = Join-Path $env:LOCALAPPDATA 'QuPath-0.7.0\QuPath-0.7.0.exe' }
    if (Test-Path $exe) {
        # Through Explorer, so QuPath gets the user's own environment. Started
        # from this script it inherits whatever launched the script, and from
        # Git Bash that PATH has lost the CUDA folders: DJL then finds no GPU
        # and loads the CPU-only PyTorch for the whole session.
        Start-Process explorer.exe -ArgumentList "`"$exe`""
        Write-Host "Started $exe. Check Extensions > Spatial Toolkit > About: it should say $version."
    } else {
        Write-Host "Installed. Start QuPath yourself (not found at $exe)."
    }
}
