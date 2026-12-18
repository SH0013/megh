<#
.SYNOPSIS
Installs the release TV build on a Fire TV / Android TV over adb, but not while
someone is watching something on it.

.DESCRIPTION
Refuses (exit 2) when a player is in front: Megh's own, or another app's
(Prime Video, Netflix, Plex, YouTube, Kodi...). Installing kills Megh's player
mid-film. -Force installs anyway, closing Megh's player first so it saves the
position. If Megh was on screen, it's reopened afterwards.

.EXAMPLE
pwsh scripts/tv-install.ps1 -Device 10.0.0.202
$env:MEGH_TV = "10.0.0.202"; pwsh scripts/tv-install.ps1
#>
param(
    [string]$Device = $env:MEGH_TV,
    [string]$Abi = "armeabi-v7a",
    [switch]$Force
)
$ErrorActionPreference = "Stop"
if (-not $Device) { Write-Error "Which TV? Pass -Device <ip> or set MEGH_TV."; exit 1 }
if ($Device -notmatch ":\d+$") { $Device = "${Device}:5555" }

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$adb = Join-Path $sdk "platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }

$apk = Join-Path $PSScriptRoot "..\tv\build\outputs\apk\release\tv-$Abi-release.apk"
if (-not (Test-Path $apk)) { Write-Error "No ${apk}: build with ./gradlew :tv:assembleRelease first."; exit 1 }

& $adb connect $Device | Out-Null
$front = (& $adb -s $Device shell "dumpsys activity activities | grep mFocusedActivity") -join " "
if ($LASTEXITCODE -ne 0 -or -not $front) { Write-Error "Can't reach $Device over adb (asleep, or a debugging prompt waiting on the TV?)."; exit 1 }

$playing = $front -match "PlayerActivity|Playback|\.avod|com\.netflix|com\.plexapp|youtube|org\.xbmc|VideoPlayer"
$meghInFront = $front -match "dev\.megh\.cinema/"
if ($playing) {
    if (-not $Force) {
        Write-Host "Something is playing on the TV ($($front.Trim())). Not installing; -Force to install anyway."
        exit 2
    }
    if ($front -match "dev\.megh\.cinema/dev\.megh\.tv\.ui\.PlayerActivity") {
        # Back closes Megh's player, which saves where it was left.
        & $adb -s $Device shell input keyevent KEYCODE_BACK
        Start-Sleep -Seconds 2
    }
}

& $adb -s $Device install -r $apk
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
# Android 7 (Fire OS 6) installs apps uncompiled and compiles them only when
# the device is idle; until then Home stutters while the JIT works. Compile
# now (about 15 s). Measured on a Fire TV Stick 4K: p90 frame 43 -> 27 ms.
& $adb -s $Device shell cmd package compile -m speed -f dev.megh.cinema | Out-Null
if ($meghInFront) { & $adb -s $Device shell am start -n dev.megh.cinema/dev.megh.tv.ui.TvLauncherActivity | Out-Null }
Write-Host "Installed $(Split-Path $apk -Leaf) on $Device."
