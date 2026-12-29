; Makes VoiceRemote-Setup.exe. GitHub runs this; see .github/workflows/build.yml
#ifndef Version
  #define Version "3.0"
#endif

[Setup]
AppId={{6C1E6B0B-7E0C-4B57-9C0A-5D0B3C6E2A11}
AppName=Voice Remote
AppVersion={#Version}
AppPublisher=bhuvan849
DefaultDirName={autopf}\Voice Remote
DisableProgramGroupPage=yes
; Installs for you only, so it needs no administrator password
PrivilegesRequired=lowest
OutputDir=..\dist
OutputBaseFilename=VoiceRemote-Setup
SetupIconFile=..\laptop\icon.ico
UninstallDisplayIcon={app}\VoiceRemote.exe
WizardStyle=modern
CloseApplications=force

[Files]
Source: "..\laptop\dist\VoiceRemote\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion

[Icons]
Name: "{autoprograms}\Voice Remote"; Filename: "{app}\VoiceRemote.exe"

[Registry]
; Adds nothing, but removes "start with Windows" when uninstalling
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: none; ValueName: "VoiceRemote"; Flags: uninsdeletevalue

[Run]
Filename: "{app}\VoiceRemote.exe"; Description: "Open Voice Remote"; Flags: nowait postinstall

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/f /im VoiceRemote.exe"; Flags: runhidden; RunOnceId: "Stop"
