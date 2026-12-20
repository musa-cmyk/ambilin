# Installs the freshly built Ambilin setup on the CI machine and checks it really works:
# app self-test, real conversions with the bundled yt-dlp + FFmpeg, QuickJS, installed size.
param([Parameter(Mandatory = $true)][string]$Setup)
$ErrorActionPreference = "Stop"
$media = Resolve-Path "$PSScriptRoot\..\tests\media"

Start-Process -FilePath $Setup -ArgumentList "/S" -Wait
$dir = Join-Path $env:LOCALAPPDATA "Ambilin"
if (-not (Test-Path $dir)) { throw "Folder instalasi tidak ditemukan: $dir" }
$exe = Get-ChildItem $dir -Filter *.exe | Where-Object { $_.Name -notmatch "uninstall" } | Select-Object -First 1
Write-Host "Terpasang di $dir ($($exe.Name))"
Get-ChildItem $dir -Recurse | Select-Object FullName, Length | Format-Table -AutoSize | Out-String -Width 200 | Write-Host

# 1. The app's own check (no window)
$report = Join-Path $env:RUNNER_TEMP "self-test.json"
$p = Start-Process -FilePath $exe.FullName -ArgumentList "--self-test", "`"$report`"" -Wait -PassThru
Get-Content $report | Write-Host
if ($p.ExitCode -ne 0) { throw "Self-test gagal (kode $($p.ExitCode))" }

# 2. Real conversions with the bundled tools
$bin = Join-Path $dir "bin"
$ytdlp = Join-Path $bin "yt-dlp.exe"; $ffmpeg = Join-Path $bin "ffmpeg.exe"; $qjs = Join-Path $bin "qjs.exe"
$out = Join-Path $env:RUNNER_TEMP "uji"; New-Item -ItemType Directory -Force $out | Out-Null
function Uri($f) { ([System.Uri](Join-Path $media $f)).AbsoluteUri }
$common = @("--enable-file-urls", "--no-warnings", "--ffmpeg-location", $ffmpeg, "--js-runtimes", "quickjs:$qjs")
& $ytdlp @common -x --audio-format mp3 --audio-quality 192K -o "$out\opus2mp3.%(ext)s" (Uri "klip.webm")
& $ytdlp @common -x --audio-format m4a --audio-quality 0 -o "$out\aac2m4a.%(ext)s" (Uri "klip.mp4")
& $ytdlp @common -f "bv*+ba/b" --merge-output-format mp4 --remux-video mp4 -o "$out\webm2mp4.%(ext)s" (Uri "klip.webm")
& $ffmpeg -hide_banner -loglevel error -y -i (Join-Path $media "klip.mp4") -an -c copy "$out\v.mp4"
& $ffmpeg -hide_banner -loglevel error -y -i (Join-Path $media "klip.webm") -vn -c copy "$out\a.webm"
& $ffmpeg -hide_banner -loglevel error -y -i "$out\v.mp4" -i "$out\a.webm" -c copy -map 0:v:0 -map 1:a:0 "$out\merged.mkv"
foreach ($f in @("opus2mp3.mp3", "aac2m4a.m4a", "webm2mp4.mp4", "merged.mkv")) {
  $path = Join-Path $out $f
  if (-not (Test-Path $path) -or (Get-Item $path).Length -lt 10000) { throw "Konversi gagal: $f" }
  $probe = (& $ffmpeg -hide_banner -i $path 2>&1 | Select-String "Stream #") -join " | "
  if (-not $probe) { throw "Berkas hasil tidak terbaca: $f" }
  Write-Host ("OK {0,-14} {1,8:N0} B  {2}" -f $f, (Get-Item $path).Length, $probe)
}

# 3. QuickJS answers, and yt-dlp sees it
$js = & $qjs -e "console.log(6*7)"
if ("$js".Trim() -ne "42") { throw "QuickJS tidak jalan: $js" }
Write-Host "QuickJS OK"
(& $ytdlp -v @common --simulate (Uri "klip.mp4") 2>&1 | Select-String -Pattern "JS runtime", "yt-dlp version", "ffmpeg") | ForEach-Object { Write-Host "  $_" }

# 4. Size
$size = (Get-ChildItem $dir -Recurse | Measure-Object Length -Sum).Sum / 1MB
Write-Host ("Ukuran terpasang: {0:N1} MB; installer: {1:N1} MB" -f $size, ((Get-Item $Setup).Length / 1MB))
