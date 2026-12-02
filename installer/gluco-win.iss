; Instalator GlucoLED dla Windows (Inno Setup 6). Budowany przez GitHub Actions.
#define AppVer "1.6.0"

[Setup]
AppId={{6B1F3C2E-8A4D-4F7E-9C21-5D0A7E3B9F11}
AppName=GlucoLED
AppVersion={#AppVer}
AppPublisher=Radkozi
DefaultDirName={localappdata}\Programs\GlucoLED-Win
DefaultGroupName=GlucoLED
DisableProgramGroupPage=yes
DisableDirPage=yes
PrivilegesRequired=lowest
OutputDir=..\out
OutputBaseFilename=gluco-win
Compression=lzma2
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
UninstallDisplayIcon={app}\GlucoLED.exe
CloseApplications=yes

[Languages]
Name: "pl"; MessagesFile: "compiler:Languages\Polish.isl"

[Tasks]
Name: "desktopicon"; Description: "Skrót na pulpicie"
Name: "autostart"; Description: "Uruchamiaj GlucoLED razem z Windows"; Flags: unchecked

[Files]
Source: "..\build\dist\GlucoLED\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion

[Icons]
Name: "{group}\GlucoLED"; Filename: "{app}\GlucoLED.exe"
Name: "{group}\Odinstaluj GlucoLED"; Filename: "{uninstallexe}"
Name: "{userdesktop}\GlucoLED"; Filename: "{app}\GlucoLED.exe"; Tasks: desktopicon
Name: "{userstartup}\GlucoLED"; Filename: "{app}\GlucoLED.exe"; Tasks: autostart

[Run]
Filename: "{app}\GlucoLED.exe"; Description: "Uruchom GlucoLED"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{cmd}"; Parameters: "/c taskkill /im GlucoLED.exe /f"; Flags: runhidden; RunOnceId: "KillApp"
