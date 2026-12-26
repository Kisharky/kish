# Writes down what Kish and the phone's sound do, for finding a problem. Runs on plain Windows PowerShell 5.1.
# It only reads: Kish's own notes (never what was said) and the state of the phone's sound, microphone and headset. Nothing on the phone
# is changed, nothing leaves this computer, and Bluetooth addresses are blanked out. Closing the window stops it.
param([string]$Adb, [int]$Seconds = 2700, [int]$Pause = 2)
$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }

$out = Join-Path $PSScriptRoot 'log'
$tags = 'HermesGlasses:V', 'AS.AudioDeviceBroker:V', 'AS.BtHelper:V', 'AS.AudioService:I', 'HeadsetStateMachine:V', 'HeadsetService:V', 'BluetoothHeadset:I', 'AudioRecord:I', '*:S'
$telling = 'communication|sco|audio ?mode|mode owner|session:\d|silenced|rec (start|stop|update)|app\.hermesglasses'

function Say($text, $colour = 'White') { Write-Host $text -ForegroundColor $colour }

# adb writes ordinary messages to the error stream, which PowerShell 5.1 would treat as a failure.
function Adb { $ErrorActionPreference = 'Continue'; @(& $script:Adb @args 2>&1 | ForEach-Object { "$_" }) }

function Note($file, $lines) {
    $clean = @($lines) -replace '(?i)\b([0-9a-fx]{2}:){4,5}[0-9a-fx]{2}\b', '[address]'
    if ($clean.Count) { Add-Content -Encoding UTF8 -Path (Join-Path $out $file) -Value $clean }
}

function Tell($text, $colour = 'White') {
    if ($script:told -eq $text) { return }
    $script:told = $text
    Say $text $colour
    Note 'state.txt' "$(Get-Date -Format 'HH:mm:ss') $text"
}

function Get-Adb {
    $home_ = Join-Path $env:LOCALAPPDATA 'Kish'
    $exe = Join-Path $home_ 'platform-tools\adb.exe'
    if (Test-Path $exe) { return $exe }
    Say "Getting Google's phone tool (about 8 MB, only the first time)..."
    New-Item -ItemType Directory -Force $home_ | Out-Null
    $zip = Join-Path $home_ 'platform-tools.zip'
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $ProgressPreference = 'SilentlyContinue'
    Invoke-WebRequest -UseBasicParsing 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
    Expand-Archive -Force $zip $home_
    Remove-Item $zip
    $exe
}

# The phone on the cable. A watch, or anything connected over Wi-Fi, is left alone.
function Find-Phone {
    $waiting = $false
    foreach ($line in (Adb devices)) {
        if ($line -notmatch '^([^\s:]+)\s+(device|unauthorized|offline)\s*$' -or $line -match '_adb-tls') { continue }
        $id = $Matches[1]; $is = $Matches[2]
        if ($is -eq 'device') {
            if ("$(Adb -s $id shell getprop ro.build.characteristics)" -notmatch 'watch') { return $id }
        } else { $waiting = $true }
    }
    if ($waiting) { Tell 'The phone is asking: Allow USB debugging? Unlock it and tap Allow.' 'Yellow' }
    else { Tell 'No phone yet. Plug it in, unlock it, and check that USB debugging is on.' 'Yellow' }
}

# Everything about sound at one moment.
function Look($id) {
    $file = "full-$(Get-Date -Format 'HHmmss').txt"
    Note $file (Adb -s $id shell dumpsys audio)
    Note $file '===== headset'
    $in = $false
    Note $file (Adb -s $id shell dumpsys bluetooth_manager | ForEach-Object {
        if ($_ -match '^\s*Profile: ') { $in = $_ -match 'Profile: HeadsetService' }
        if ($in) { $_ }
    })
    Note $file '===== recording'
    Note $file (Adb -s $id shell dumpsys media.audio_policy)
}

if (-not $Adb) { $Adb = Get-Adb }
$script:Adb = $Adb
$script:told = ''
New-Item -ItemType Directory -Force $out | Out-Null
Get-ChildItem $out -Filter *.txt | Remove-Item

$until = (Get-Date).AddSeconds($Seconds)
$phone = $null; $since = $null; $last = @(); $before = @(); $looks = 0
while ((Get-Date) -lt $until) {
    if (-not $phone) {
        $phone = Find-Phone
        if (-not $phone) { Start-Sleep -Seconds $Pause; continue }
        Tell 'Connected. Leave this window open and go back to Claude.' 'Green'
        Note 'state.txt' (Adb -s $phone shell getprop ro.build.version.release)
        Note 'state.txt' (@(Adb -s $phone shell dumpsys package app.hermesglasses) -match 'versionName|RECORD_AUDIO|BLUETOOTH_CONNECT')
        Look $phone
    }
    if ("$(Adb -s $phone get-state)".Trim() -ne 'device') { Tell 'The cable came out. Plug it in again.' 'Yellow'; $phone = $null; continue }

    # The first time everything the phone still remembers, then only what is new.
    $from = if ($since) { @('-T', $since) } else { @() }
    $all = @(Adb -s $phone logcat -d -v time @from @tags) -match '^\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}'
    $new = @($all | Where-Object { $last -notcontains $_ -and (-not $since -or [string]::CompareOrdinal($_.Substring(0, 18), $since) -ge 0) })
    if ($new.Count) {
        Note 'kish.txt' $new
        $since = $new[-1].Substring(0, 18)
        $last = @($all | Where-Object { $_.StartsWith($since) })
    }

    $now = @(Adb -s $phone shell dumpsys audio) -match $telling
    $changed = @($now | Where-Object { $before -notcontains $_ })
    if ($changed.Count) { Note 'sound.txt' (@("--- $(Get-Date -Format 'HH:mm:ss')") + $changed) }
    $before = $now

    # A call or the wait for the wake phrase just began: how things are once they have settled.
    if ($looks -lt 15 -and ($changed -match 'app\.hermesglasses')) { $looks++; Start-Sleep -Seconds 2; Look $phone }
    Start-Sleep -Seconds $Pause
}
Tell 'Finished. You can close this window and unplug the phone.' 'Green'
