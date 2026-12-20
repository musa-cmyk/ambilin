# Builds the Windows package for Ambilin: embeddable Python + packages + app, then a smoke test.
# Usage (GitHub Actions, windows-latest):  pwsh desktop/installer/build.ps1 -Version 1.0.14
param([Parameter(Mandatory = $true)][string]$Version)
$ErrorActionPreference = "Stop"
$PyVer = "3.12.8"
$Root = Resolve-Path "$PSScriptRoot\..\.."
$Out = Join-Path $Root "build\Ambilin"
$Py = Join-Path $Out "python"

Remove-Item -Recurse -Force (Join-Path $Root "build") -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $Py | Out-Null

# 1. Official embeddable Python
$zip = Join-Path $env:RUNNER_TEMP "python-embed.zip"
Invoke-WebRequest "https://www.python.org/ftp/python/$PyVer/python-$PyVer-embed-amd64.zip" -OutFile $zip
Expand-Archive $zip -DestinationPath $Py -Force

# Let it see site-packages and the app folder (one level up), and enable `import site`.
$pth = Get-ChildItem $Py -Filter "python*._pth" | Select-Object -First 1
$zipName = (Get-ChildItem $Py -Filter "python3*.zip" | Select-Object -First 1).Name
@($zipName, ".", "Lib\site-packages", "..", "import site") | Set-Content -Encoding ascii $pth.FullName

# 2. Packages (built by the runner's matching CPython 3.12), incl. pip for later self-updates of yt-dlp
$site = Join-Path $Py "Lib\site-packages"
$reqs = Get-Content (Join-Path $Root "desktop\requirements.txt") | Where-Object { $_ -and $_ -notmatch "^\s*deno" }
python -m pip install --disable-pip-version-check --no-warn-script-location --target $site pip @reqs
if ($LASTEXITCODE -ne 0) { throw "Gagal memasang paket Python" }
# deno (JavaScript runtime used by yt-dlp for YouTube) is optional: don't fail the build without it.
python -m pip install --disable-pip-version-check --no-warn-script-location --upgrade --target $site deno
if ($LASTEXITCODE -ne 0) { Write-Warning "deno tidak terpasang; YouTube tetap jalan dengan format terbatas." ; $global:LASTEXITCODE = 0 }

# 3. The app
foreach ($item in @("app.py", "standar", "templates", "static", "README.md")) {
  Copy-Item -Recurse (Join-Path $Root "desktop\$item") $Out
}
Copy-Item (Join-Path $Root "LICENSE"), (Join-Path $Root "NOTICE") $Out
Copy-Item (Join-Path $PSScriptRoot "ambilin.ico") $Out
Set-Content -Encoding ascii (Join-Path $Out "VERSION") $Version
Get-ChildItem $Out -Recurse -Directory -Filter "__pycache__" | Remove-Item -Recurse -Force

# 4. Smoke test: imports, pip, and the server answering on its port
Push-Location $Out
& "$Py\python.exe" -c "import yt_dlp, flask, gallery_dl, imageio_ffmpeg, standar; print('impor OK, yt-dlp', yt_dlp.version.__version__)"
if ($LASTEXITCODE -ne 0) { throw "Impor paket gagal" }
& "$Py\python.exe" -m pip --version
if ($LASTEXITCODE -ne 0) { throw "pip tidak jalan" }
$deno = Get-ChildItem $Py -Recurse -Filter "deno.exe" | Select-Object -First 1
if ($deno) { & $deno.FullName --version | Select-Object -First 1; Write-Host "deno ada di $($deno.FullName.Substring($Out.Length))" }
else { Write-Warning "deno.exe tidak ditemukan; YouTube tetap jalan dengan format terbatas." }
$env:SD_NO_BROWSER = "1"; $env:SD_PORT = "8799"; $env:AMBILIN_NO_SELF_UPDATE = "1"
$server = Start-Process -FilePath "$Py\python.exe" -ArgumentList "app.py" -PassThru -NoNewWindow
try {
  $ok = $false
  foreach ($i in 1..30) {
    Start-Sleep -Seconds 2
    try {
      $state = Invoke-RestMethod "http://127.0.0.1:8799/standar/state" -TimeoutSec 5
      $page = Invoke-WebRequest "http://127.0.0.1:8799/" -UseBasicParsing -TimeoutSec 5
      if ($state.version -eq $Version -and $page.Content -match "standar.js") { $ok = $true; break }
    } catch { }
  }
  if (-not $ok) { throw "Server Ambilin tidak menjawab dengan benar" }
  Write-Host "Uji server OK: versi $($state.version), $($state.config.attribution)"
} finally {
  Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue
}
Pop-Location
# Remove files the smoke test created
foreach ($f in @("standar.json", "settings.json", "riwayat.json", "diagnostik.log", "bin", "_tmp")) {
  Remove-Item -Recurse -Force (Join-Path $Out $f) -ErrorAction SilentlyContinue
}
Get-ChildItem $Out -Recurse -Directory -Filter "__pycache__" | Remove-Item -Recurse -Force
Write-Host ("Paket siap: {0:N0} MB" -f ((Get-ChildItem $Out -Recurse | Measure-Object Length -Sum).Sum / 1MB))
