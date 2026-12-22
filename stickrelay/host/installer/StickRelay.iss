; Compile with Inno Setup 6.7+ after cargo build --release --locked --bins.
#define Version "0.8.1"
#define DriverName "ViGEmBus_1.22.0_x64_x86_arm64.exe"
#define DriverUrl "https://github.com/nefarius/ViGEmBus/releases/download/v1.22.0/" + DriverName
#define DriverHash "89220a7865076b342892f98865f3499fb7c4cfd673159e89d352c360fd014c6a"

[Setup]
AppId=ChrisMisquith.StickRelay
AppName=StickRelay
AppVersion={#Version}
AppPublisher=Chris Misquith
AppPublisherURL=https://github.com/ChrisMisquith/StickRelay
AppSupportURL=https://github.com/ChrisMisquith/StickRelay/issues
DefaultDirName={localappdata}\Programs\StickRelay
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
DisableProgramGroupPage=yes
DisableDirPage=yes
UsePreviousTasks=no
WizardStyle=modern
SetupIconFile=StickRelay.ico
UninstallDisplayIcon={app}\StickRelay.ico
OutputDir=..\target\installer
OutputBaseFilename=StickRelay-{#Version}-windows-x64-setup
Compression=lzma2
SolidCompression=yes
VersionInfoVersion={#Version}.0
VersionInfoProductName=StickRelay

[Tasks]
Name: driver; Description: "Download and run ViGEmBus 1.22.0 from Nefarius (requires administrator approval)"; GroupDescription: "Required virtual controller driver"; Check: NeedDriver
Name: desktopicon; Description: "Create a desktop shortcut"; GroupDescription: "Shortcuts"; Flags: unchecked

[Files]
Source: "..\target\release\stickrelay.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\target\release\tilt-controller-host.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "THIRD-PARTY.txt"; DestDir: "{app}"; Flags: ignoreversion
Source: "StickRelay.ico"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\..\..\LICENSE"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "{#DriverUrl}"; DestName: "{#DriverName}"; DestDir: "{tmp}"; ExternalSize: 6278576; Hash: "{#DriverHash}"; Tasks: driver; Check: NeedDriver; Flags: external download ignoreversion deleteafterinstall

[Icons]
Name: "{userprograms}\StickRelay"; Filename: "{app}\stickrelay.exe"; IconFilename: "{app}\StickRelay.ico"
Name: "{userdesktop}\StickRelay"; Filename: "{app}\stickrelay.exe"; IconFilename: "{app}\StickRelay.ico"; Tasks: desktopicon

[Run]
Filename: "{tmp}\{#DriverName}"; Description: "Install ViGEmBus"; StatusMsg: "Finish the ViGEmBus wizard to enable the virtual gamepad."; Tasks: driver; Check: NeedDriver; Flags: shellexec waituntilterminated skipifsilent
Filename: "{app}\stickrelay.exe"; Description: "Open StickRelay"; Flags: nowait postinstall skipifsilent

[Code]
function DriverPresent: Boolean;
begin
  Result := RegKeyExists(HKLM64, 'SYSTEM\CurrentControlSet\Services\ViGEmBus') and
            FileExists(ExpandConstant('{sys}\drivers\ViGEmBus.sys'));
end;

function NeedDriver: Boolean;
begin
  Result := not WizardSilent and not DriverPresent;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if (CurStep = ssDone) and NeedDriver then
    MsgBox('StickRelay needs ViGEmBus. Run setup again to install the driver, then restart Windows if prompted.', mbInformation, MB_OK);
end;
