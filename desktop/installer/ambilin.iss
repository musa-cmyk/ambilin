; Ambilin for Windows: per-user install (no admin), Start menu + optional desktop shortcut.
; Built by GitHub Actions: ISCC /DAppVersion=1.0.N /DBuildNo=N ambilin.iss

#ifndef AppVersion
  #define AppVersion "0.0.0"
#endif
#ifndef BuildNo
  #define BuildNo "0"
#endif

[Setup]
AppId={{B4F7C1D2-5E8A-4C3B-9D6F-A1B2C3D4E5F6}
AppName=Ambilin
AppVersion={#AppVersion}
AppVerName=Ambilin {#AppVersion}
AppPublisher=musa-cmyk · Ruang Digital
AppPublisherURL=https://github.com/musa-cmyk/ambilin
AppSupportURL=https://github.com/musa-cmyk/ambilin/issues
AppUpdatesURL=https://github.com/musa-cmyk/ambilin/releases/latest
AppCopyright=Copyright (C) 2026 musa-cmyk · Ruang Digital (GPL-3.0-or-later)
DefaultDirName={localappdata}\Programs\Ambilin
DisableProgramGroupPage=yes
DisableDirPage=auto
PrivilegesRequired=lowest
OutputDir=..\..\out
OutputBaseFilename=Ambilin-Laptop-Setup-{#BuildNo}
SetupIconFile=ambilin.ico
UninstallDisplayIcon={app}\ambilin.ico
UninstallDisplayName=Ambilin
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64

[Tasks]
Name: "desktopicon"; Description: "Buat pintasan di Desktop"; GroupDescription: "Pintasan:"

[InstallDelete]
; Replace the bundled Python cleanly on updates (settings, history and logins are kept).
Type: filesandordirs; Name: "{app}\python"

[Files]
Source: "..\..\build\Ambilin\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion

[Icons]
Name: "{autoprograms}\Ambilin"; Filename: "{app}\python\python.exe"; Parameters: """{app}\app.py"""; WorkingDir: "{app}"; IconFilename: "{app}\ambilin.ico"; Comment: "Ambilin · by musa-cmyk"
Name: "{autodesktop}\Ambilin"; Filename: "{app}\python\python.exe"; Parameters: """{app}\app.py"""; WorkingDir: "{app}"; IconFilename: "{app}\ambilin.ico"; Comment: "Ambilin · by musa-cmyk"; Tasks: desktopicon

[Run]
Filename: "{app}\python\python.exe"; Parameters: """{app}\app.py"""; WorkingDir: "{app}"; Description: "Jalankan Ambilin sekarang"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
Type: filesandordirs; Name: "{app}\python"
Type: filesandordirs; Name: "{app}\bin"
Type: filesandordirs; Name: "{app}\_tmp"
Type: filesandordirs; Name: "{app}\__pycache__"
Type: filesandordirs; Name: "{app}\standar\__pycache__"
