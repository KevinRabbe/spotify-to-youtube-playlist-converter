@echo off
setlocal

REM Turn starting the music server at Windows sign-in on, or off again.
REM It only adds or removes one shortcut in this user's Startup folder.

set "SERVER_SCRIPT=%~dp0start_music_library.cmd"
set "SERVER_FOLDER=%~dp0."

powershell -NoProfile -Command "$ErrorActionPreference = 'Stop'; $link = Join-Path ([Environment]::GetFolderPath('Startup')) 'Personal Music server.lnk'; if (Test-Path -LiteralPath $link) { Remove-Item -LiteralPath $link; Write-Host 'Autostart is now OFF. A server that is already running keeps running.' } else { $s = (New-Object -ComObject WScript.Shell).CreateShortcut($link); $s.TargetPath = $env:SERVER_SCRIPT; $s.WorkingDirectory = $env:SERVER_FOLDER; $s.WindowStyle = 7; $s.Save(); Write-Host 'Autostart is now ON. The server starts in a minimized window when you sign in to Windows.' }"
if errorlevel 1 echo [ERROR] Autostart was not changed. See the message above.

echo.
echo Run this file again to switch it back.
pause
endlocal
