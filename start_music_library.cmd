@echo off
setlocal

REM Start the local Personal Music Library server.
REM By default it listens only on 127.0.0.1:8000.

pushd "%~dp0"

REM Run through python.exe: the other launchers in .venv store the folder path
REM they were installed in and stop working when the project folder is renamed.
if not exist ".venv\Scripts\python.exe" (
  echo [ERROR] Could not find .venv\Scripts\python.exe
  echo Create the virtual environment and install requirements first.
  echo.
  pause
  popd
  exit /b 1
)

".venv\Scripts\python.exe" run_server.py
if errorlevel 1 (
  echo.
  echo The music server is not running from this window. See the message above.
  pause
)

popd
endlocal
