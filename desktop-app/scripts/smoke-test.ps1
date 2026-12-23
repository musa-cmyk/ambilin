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
# Cut 0:01-0:04 (download-sections) and subtitles (vtt -> srt, embedded as mov_text)
# (yt-dlp cuts only from http(s) links, as in real use: serve the test media over http)
$srv = Start-Process -FilePath python -ArgumentList "-m", "http.server", "8765", "--bind", "127.0.0.1" -WorkingDirectory $media -PassThru -WindowStyle Hidden
Start-Sleep -Seconds 3
& $ytdlp @common -f "bv*+ba/b" --merge-output-format mp4 --download-sections "*1-4" -o "$out\potong.%(ext)s" "http://127.0.0.1:8765/klip.mp4"
Stop-Process -Id $srv.Id -Force -ErrorAction SilentlyContinue
# Cutting a YouTube video makes FFmpeg read over HTTPS (Windows TLS): test against a real HTTPS server
$https = "https://raw.githubusercontent.com/musa-cmyk/ambilin/main/desktop-app/tests/media/klip.mp4"
& $ffmpeg -hide_banner -loglevel error -y -ss 1 -i $https -t 2 -c copy "$out\https.mp4"
if (-not (Test-Path "$out\https.mp4") -or (Get-Item "$out\https.mp4").Length -lt 10000) { throw "FFmpeg tidak bisa membaca HTTPS" }
& $ytdlp @common -f "bv*+ba/b" --merge-output-format mp4 --download-sections "*1-4" -o "$out\potong-https.%(ext)s" $https
$hd = (& $ffmpeg -hide_banner -i "$out\potong-https.mp4" 2>&1 | Select-String "Duration") -join ""
Write-Host "Potongan HTTPS: $hd"
if ($hd -notmatch "00:00:0[2-4]") { throw "Potong klip lewat HTTPS gagal: $hd" }
$cutDur = (& $ffmpeg -hide_banner -i "$out\potong.mp4" 2>&1 | Select-String "Duration") -join ""
Write-Host "Potongan: $cutDur"
if ($cutDur -notmatch "00:00:0[2-4]") { throw "Potong klip tidak tepat: $cutDur" }
& $ffmpeg -hide_banner -loglevel error -y -i (Join-Path $media "uji.id.vtt") "$out\uji.id.srt"
if (-not (Select-String -Path "$out\uji.id.srt" -Pattern "Halo" -Quiet)) { throw "Konversi subtitle VTT ke SRT gagal" }
& $ffmpeg -hide_banner -loglevel error -y -i (Join-Path $media "klip.mp4") -i "$out\uji.id.srt" -map 0 -map 1 -c copy -c:s mov_text -metadata:s:s:0 language=ind "$out\bersub.mp4"
$subStream = (& $ffmpeg -hide_banner -i "$out\bersub.mp4" 2>&1 | Select-String "Subtitle") -join ""
Write-Host "Subtitle tertempel: $subStream"
if ($subStream -notmatch "mov_text") { throw "Subtitle tidak tertempel ke MP4" }

foreach ($f in @("opus2mp3.mp3", "aac2m4a.m4a", "webm2mp4.mp4", "merged.mkv", "potong.mp4")) {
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

# 3b. "Percepat YouTube": the Deno download the app uses must contain deno.exe that yt-dlp accepts
$dz = Join-Path $env:RUNNER_TEMP "deno.zip"
Invoke-WebRequest "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip" -OutFile $dz
$dd = Join-Path $env:RUNNER_TEMP "deno"; Expand-Archive $dz $dd -Force
$deno = Join-Path $dd "deno.exe"
if (-not (Test-Path $deno)) { throw "deno.exe tidak ada di arsip Deno" }
$rt = (& $ytdlp -v --js-runtimes "deno:$deno" --js-runtimes node --js-runtimes "quickjs:$qjs" --enable-file-urls --simulate (Uri "klip.mp4") 2>&1 | Select-String "JS runtimes") -join ""
Write-Host "Dengan Deno: $rt"
if ($rt -notmatch "deno") { throw "yt-dlp tidak memakai Deno" }
Write-Host ("Arsip Deno: {0:N1} MB" -f ((Get-Item $dz).Length / 1MB))

# 4. Size
$size = (Get-ChildItem $dir -Recurse | Measure-Object Length -Sum).Sum / 1MB
Write-Host ("Ukuran terpasang: {0:N1} MB; installer: {1:N1} MB" -f $size, ((Get-Item $Setup).Length / 1MB))

# 5. The real window: take a picture of it (printed small into the log)
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
function Photo([string]$name, [int]$w) {
  $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
  $bmp = New-Object System.Drawing.Bitmap $b.Width, $b.Height
  [System.Drawing.Graphics]::FromImage($bmp).CopyFromScreen($b.Location, [System.Drawing.Point]::Empty, $b.Size)
  $small = New-Object System.Drawing.Bitmap $bmp, $w, ([int]($w * $b.Height / $b.Width))
  $ms = New-Object System.IO.MemoryStream
  $small.Save($ms, [System.Drawing.Imaging.ImageFormat]::Jpeg)
  $t = [Convert]::ToBase64String($ms.ToArray())
  for ($i = 0; $i -lt $t.Length; $i += 3000) { "IMG|{0}|{1}|{2}" -f $name, ($i / 3000), $t.Substring($i, [Math]::Min(3000, $t.Length - $i)) }
}
Photo "pemanasan.jpg" 420 | Out-Null
# Build machines have Windows' animation effects off, which gives the calm version: turn them on to film the motion
Add-Type 'using System; using System.Runtime.InteropServices; public class Spi { [DllImport("user32.dll", SetLastError=true)] public static extern bool SystemParametersInfo(uint a, uint b, IntPtr c, uint d); }'
[Spi]::SystemParametersInfo(0x1043, 0, [IntPtr]1, 3) | Out-Null
# First start prepares WebView2 (slow on a fresh machine); film the second one, like everyday use
$app = Start-Process -FilePath $exe.FullName -PassThru; Start-Sleep -Seconds 20
if ($app.HasExited) { throw "Jendela Ambilin menutup sendiri saat dibuka" }
Stop-Process -Id $app.Id -Force; Start-Sleep -Seconds 3
$app = Start-Process -FilePath $exe.FullName -PassThru
$lines = @()
for ($n = 10; $n -lt 58; $n++) { $lines += Photo "buka-$n.jpg" 420; Start-Sleep -Milliseconds 60 } # the opening animation
Start-Sleep -Seconds 9
$lines += Photo "jendela.jpg" 1024
$lines | ForEach-Object { Write-Host $_ }
if ($app.HasExited) { throw "Jendela Ambilin menutup sendiri saat dibuka" }

# 6. "Perbarui sekarang": with that window still open, update to the latest release through the app's own code
$latest = (Invoke-RestMethod "https://api.github.com/repos/musa-cmyk/ambilin/releases/latest" -Headers @{ Authorization = "Bearer $env:GH_TOKEN" }).tag_name.TrimStart("v")
$mine = $exe.VersionInfo.ProductVersion
$u = Start-Process -FilePath $exe.FullName -ArgumentList "--test-update" -Wait:$false -PassThru
if (-not $u.WaitForExit(300000)) { throw "Uji update tidak selesai" }
if ($u.ExitCode -ne 0) { throw "Uji update gagal (kode $($u.ExitCode))" }
$deadline = (Get-Date).AddSeconds(120)
do { Start-Sleep -Seconds 2; $now = (Get-Item $exe.FullName -ErrorAction SilentlyContinue).VersionInfo.ProductVersion } while ($now -ne $latest -and (Get-Date) -lt $deadline)
Write-Host "Update: $mine -> $now (rilis terbaru $latest)"
if ($now -ne $latest) { throw "Installer pembaruan tidak mengganti aplikasi" }
Start-Sleep -Seconds 8
$run = Get-Process | Where-Object { $_.Path -eq $exe.FullName }
Write-Host "Ambilin terbuka lagi setelah update: $([bool]$run)"
if (-not $run) { throw "Ambilin tidak terbuka lagi setelah update" }
$run | Stop-Process -Force
