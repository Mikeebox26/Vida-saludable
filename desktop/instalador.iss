; Instalador de Vida Saludable para Windows (Inno Setup). Lo compila GitHub Actions.
#define Version GetEnv("VS_VERSION")
#if Version == ""
  #define Version "0.2.0"
#endif

[Setup]
AppId={{6F2B7C1E-4D3A-4B8E-9C21-5A7E0B9D3F14}
AppName=Vida Saludable
AppVersion={#Version}
AppPublisher=Vida Saludable
DefaultDirName={autopf}\VidaSaludable
DisableProgramGroupPage=yes
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=build\instalador
OutputBaseFilename=VidaSaludable-Windows-{#Version}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
SetupIconFile=build\iconos\vida.ico
UninstallDisplayIcon={app}\VidaSaludable.exe
UninstallDisplayName=Vida Saludable

[Languages]
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"

[Files]
Source: "build\jpackage\VidaSaludable\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion
Source: "build\iconos\*.ico"; DestDir: "{app}\iconos"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\Vida Saludable"; Filename: "{app}\VidaSaludable.exe"
Name: "{autodesktop}\Vida Saludable"; Filename: "{app}\VidaSaludable.exe"
Name: "{autoprograms}\Crece TV"; Filename: "{app}\VidaSaludable.exe"; Parameters: "--crece"; IconFilename: "{app}\iconos\crece-tv.ico"

[Run]
Filename: "{app}\VidaSaludable.exe"; Parameters: "--fondo"; Description: "Encender la protección y el escritorio Vida Saludable"; Flags: nowait postinstall

[Code]
// Al actualizar, cierra la copia abierta para poder reemplazar los archivos (vuelve a abrirse al terminar).
function PrepareToInstall(var NeedsRestart: Boolean): String;
var Code: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM VidaSaludable.exe', '', SW_HIDE, ewWaitUntilTerminated, Code);
  Result := '';
end;

// Desinstalar pide el PIN (lo revisa la propia app) y quita las reglas de los navegadores y el DNS.
function InitializeUninstall(): Boolean;
var Code: Integer;
    Exe: String;
begin
  Exe := ExpandConstant('{app}\VidaSaludable.exe');
  if not FileExists(Exe) then begin
    Result := True;
    exit;
  end;
  Result := Exec(Exe, '--desinstalar', '', SW_SHOW, ewWaitUntilTerminated, Code) and (Code = 0);
  if not Result then
    MsgBox('Para desinstalar Vida Saludable se necesita el PIN.', mbError, MB_OK);
end;
