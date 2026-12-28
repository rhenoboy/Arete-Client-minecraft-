; Early access installer with voice for the party.
; Puts Discord's library in Arete's own voice folder and then starts the normal Arete setup.
; The library is not in this repository and may only go out as a part of Arete, never on its own.
;
;   makensis -DSETUP=<arete setup.exe> -DLIBRARY=<discord_partner_sdk.dll> -DICON=<icon.ico> -DOUT=<result.exe> with-voice.nsi

Unicode true
Name "Arete Client (early access)"
OutFile "${OUT}"
Icon "${ICON}"
RequestExecutionLevel user
SilentInstall silent
SetCompressor lzma

VIProductVersion "0.1.0.0"
VIAddVersionKey "ProductName" "Arete Client (early access)"
VIAddVersionKey "FileDescription" "Arete Client setup, early access"
VIAddVersionKey "FileVersion" "0.1.0"
VIAddVersionKey "LegalCopyright" "rhenoboy. Party voice by Discord"

!include LogicLib.nsh
!include FileFunc.nsh

Var quiet

Section
  ; This installer has no window of its own, so ${Silent} is always true: look at the command line
  StrCpy $quiet ""
  ${GetParameters} $R0
  ClearErrors
  ${GetOptions} $R0 "/S" $R1
  ${IfNot} ${Errors}
    StrCpy $quiet "/S"
  ${EndIf}

  InitPluginsDir
  SetOutPath "$PLUGINSDIR"
  File "/oname=discord_partner_sdk.dll" "${LIBRARY}"
  SetCompress off
  File "/oname=arete-setup.exe" "${SETUP}"
  SetCompress auto

  CreateDirectory "$LOCALAPPDATA\Arete\voice"
  ClearErrors
  CopyFiles /SILENT "$PLUGINSDIR\discord_partner_sdk.dll" "$LOCALAPPDATA\Arete\voice\discord_partner_sdk.dll"
  ${If} ${Errors}
    ; Minecraft keeps the library open while somebody is in a party
    ${If} $quiet == ""
      MessageBox MB_OK|MB_ICONEXCLAMATION "Close Minecraft first, then open this installer again."
    ${EndIf}
    SetErrorLevel 2
    Quit
  ${EndIf}

  ClearErrors
  ExecWait '"$PLUGINSDIR\arete-setup.exe" $quiet' $R2
  ${If} ${Errors}
    SetErrorLevel 3
  ${Else}
    SetErrorLevel $R2
  ${EndIf}
  SetOutPath "$TEMP"
SectionEnd
