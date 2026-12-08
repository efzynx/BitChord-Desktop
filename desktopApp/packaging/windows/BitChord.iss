; Inno Setup script for BitChord Desktop Windows Installer
; Supports custom installation paths, Info/Privacy/Terms acceptance wizard,
; and seamless in-place upgrades over previous Inno Setup or jpackage MSI/EXE installs.

#ifndef AppVersion
  #define AppVersion "1.10.0"
#endif
#ifndef NumericVersion
  #define NumericVersion "1.10.0.0"
#endif
#ifndef SourceDir
  #define SourceDir "..\..\build\compose\binaries\main\app\BitChord"
#endif
#ifndef OutputDir
  #define OutputDir "..\..\build\distributions"
#endif
#ifndef IconFile
  #define IconFile "..\icons\AppIcon.ico"
#endif

[Setup]
AppId={{8F3C1D24-6A2B-4F5E-9C17-2B8D54E0A913}
AppName=BitChord Desktop
AppVersion={#AppVersion}
AppVerName=BitChord Desktop {#AppVersion}
AppPublisher=BitChord Desktop Community
AppPublisherURL=https://bitchord-desktop.efzyn.my.id
AppSupportURL=https://github.com/efzynx/BitChord-Desktop/issues
AppUpdatesURL=https://github.com/efzynx/BitChord-Desktop/releases
VersionInfoVersion={#NumericVersion}
VersionInfoProductName=BitChord Desktop
VersionInfoProductVersion={#NumericVersion}
VersionInfoTextVersion={#AppVersion}
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
DefaultDirName={autopf}\BitChord
UsePreviousAppDir=yes
DefaultGroupName=BitChord
AllowNoIcons=yes
DisableWelcomePage=no
DisableDirPage=no
DisableProgramGroupPage=yes
DisableReadyPage=no
InfoBeforeFile=about-install.txt
LicenseFile=terms-and-privacy.txt
SetupIconFile={#IconFile}
UninstallDisplayIcon={app}\BitChord.exe
UninstallDisplayName=BitChord Desktop
OutputDir={#OutputDir}
OutputBaseFilename=BitChord-{#AppVersion}
Compression=lzma2/normal
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
CloseApplicationsFilter=BitChord.exe,party-server.exe
RestartApplications=no
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[InstallDelete]
; Remove previous bundled app jars and embedded JDK runtime cleanly during overwrite upgrades
; while keeping user data untouched in %LOCALAPPDATA%\BitChord and Registry Preferences.
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\BitChord Desktop"; Filename: "{app}\BitChord.exe"
Name: "{group}\Uninstall BitChord Desktop"; Filename: "{uninstallexe}"
Name: "{autodesktop}\BitChord Desktop"; Filename: "{app}\BitChord.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Classes\bitchord"; ValueType: string; ValueName: ""; ValueData: "URL:BitChord Protocol"; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\bitchord"; ValueType: string; ValueName: "URL Protocol"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\bitchord\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\BitChord.exe"",0"
Root: HKCU; Subkey: "Software\Classes\bitchord\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\BitChord.exe"" ""%1"""

[Run]
Filename: "{app}\BitChord.exe"; Description: "{cm:LaunchProgram,BitChord Desktop}"; Flags: nowait postinstall skipifsilent

[Code]
procedure CloseRunningBitChord();
var
  ResultCode: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM BitChord.exe /T', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM party-server.exe /T', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Sleep(600);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  CloseRunningBitChord();
  Result := '';
end;

function IsManagedJvmOptionLine(const Line: String): Boolean;
begin
  Result :=
    (Pos('java-options=-Xms', Line) = 1) or
    (Pos('java-options=-Xmx', Line) = 1) or
    (Pos('java-options=-XX:+Use', Line) = 1) or
    (Pos('java-options=-XX:MaxGCPauseMillis', Line) = 1) or
    (Pos('java-options=-XX:G1PeriodicGC', Line) = 1) or
    (Pos('java-options=-Xshare:', Line) = 1);
end;

procedure SplitSpaces(const S: String; var Parts: TArrayOfString);
var
  Remaining, Token: String;
  SpacePos: Integer;
begin
  SetArrayLength(Parts, 0);
  Remaining := Trim(S);
  while Remaining <> '' do
  begin
    SpacePos := Pos(' ', Remaining);
    if SpacePos > 0 then
    begin
      Token := Trim(Copy(Remaining, 1, SpacePos - 1));
      Remaining := Trim(Copy(Remaining, SpacePos + 1, Length(Remaining)));
    end else begin
      Token := Remaining;
      Remaining := '';
    end;
    if Token <> '' then
    begin
      SetArrayLength(Parts, GetArrayLength(Parts) + 1);
      Parts[GetArrayLength(Parts) - 1] := Token;
    end;
  end;
end;

procedure ApplySavedJvmProfile();
var
  LocalData, AppData, FlagsPath, CfgPath, FlagsLine: String;
  FlagsLines, CfgLines, Tokens, OutLines: TArrayOfString;
  I, J: Integer;
  InsertedFlags: Boolean;
begin
  CfgPath := ExpandConstant('{app}\app\BitChord.cfg');
  if not FileExists(CfgPath) then
    Exit;

  FlagsPath := '';
  LocalData := GetEnv('LOCALAPPDATA');
  if (LocalData <> '') and FileExists(LocalData + '\bitchord\jvm-profile.flags') then
    FlagsPath := LocalData + '\bitchord\jvm-profile.flags'
  else begin
    AppData := GetEnv('APPDATA');
    if (AppData <> '') and FileExists(AppData + '\bitchord\jvm-profile.flags') then
      FlagsPath := AppData + '\bitchord\jvm-profile.flags';
  end;
  if FlagsPath = '' then
    Exit;

  if not LoadStringsFromFile(FlagsPath, FlagsLines) then
    Exit;
  FlagsLine := '';
  for I := 0 to GetArrayLength(FlagsLines) - 1 do
  begin
    if Trim(FlagsLines[I]) <> '' then
    begin
      FlagsLine := Trim(FlagsLines[I]);
      Break;
    end;
  end;
  if FlagsLine = '' then
    Exit;

  SplitSpaces(FlagsLine, Tokens);
  if GetArrayLength(Tokens) = 0 then
    Exit;

  if not LoadStringsFromFile(CfgPath, CfgLines) then
    Exit;

  SetArrayLength(OutLines, 0);
  InsertedFlags := False;
  for I := 0 to GetArrayLength(CfgLines) - 1 do
  begin
    if IsManagedJvmOptionLine(CfgLines[I]) then
      Continue;
    SetArrayLength(OutLines, GetArrayLength(OutLines) + 1);
    OutLines[GetArrayLength(OutLines) - 1] := CfgLines[I];
    if (Trim(CfgLines[I]) = '[JavaOptions]') and (not InsertedFlags) then
    begin
      for J := 0 to GetArrayLength(Tokens) - 1 do
      begin
        SetArrayLength(OutLines, GetArrayLength(OutLines) + 1);
        OutLines[GetArrayLength(OutLines) - 1] := 'java-options=' + Tokens[J];
      end;
      InsertedFlags := True;
    end;
  end;
  if InsertedFlags then
    SaveStringsToFile(CfgPath, OutLines, False);
end;

procedure UninstallLegacyMsiInRoot(const RootKey: Integer);
var
  UninstallPath: string;
  Subkeys: TArrayOfString;
  I: Integer;
  SubkeyPath: string;
  DisplayName: string;
  IsMsi: Cardinal;
  ResultCode: Integer;
begin
  UninstallPath := 'Software\Microsoft\Windows\CurrentVersion\Uninstall';
  if not RegGetSubkeyNames(RootKey, UninstallPath, Subkeys) then
    Exit;

  for I := 0 to GetArrayLength(Subkeys) - 1 do
  begin
    // Legacy jpackage MSI entries use a raw "{GUID}" subkey rather than Inno Setup's "{AppId}_is1".
    if (Length(Subkeys[I]) > 2) and (Subkeys[I][1] = '{') and (Pos('_is1', Subkeys[I]) = 0) then
    begin
      SubkeyPath := UninstallPath + '\' + Subkeys[I];
      if RegQueryStringValue(RootKey, SubkeyPath, 'DisplayName', DisplayName) then
      begin
        if (CompareText(DisplayName, 'BitChord') = 0) or (CompareText(DisplayName, 'BitChord Desktop') = 0) then
        begin
          IsMsi := 0;
          RegQueryDWordValue(RootKey, SubkeyPath, 'WindowsInstaller', IsMsi);
          if IsMsi = 1 then
          begin
            Exec(
              ExpandConstant('{sys}\msiexec.exe'),
              '/x ' + Subkeys[I] + ' /qn /norestart',
              '',
              SW_HIDE,
              ewWaitUntilTerminated,
              ResultCode
            );
          end;
        end;
      end;
    end;
  end;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then
  begin
    CloseRunningBitChord();
    UninstallLegacyMsiInRoot(HKCU);
    if IsAdminInstallMode then
      UninstallLegacyMsiInRoot(HKLM);
  end else if CurStep = ssPostInstall then
  begin
    ApplySavedJvmProfile();
  end;
end;
