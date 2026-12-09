@echo off
setlocal

REM Start the local Personal Music Library server.
REM By default it listens only on 127.0.0.1:8000.

pushd "%~dp0"

if not exist ".venv\Scripts\uvicorn.exe" (
  echo [ERROR] Could not find .venv\Scripts\uvicorn.exe
  echo Create the virtual environment and install requirements first.
  echo.
  pause
  popd
  exit /b 1
)

if "%APP_BIND_HOST%"=="" set APP_BIND_HOST=127.0.0.1
if "%APP_PORT%"=="" set APP_PORT=8000

echo Starting Music Library on http://%APP_BIND_HOST%:%APP_PORT%
echo Press Ctrl+C in this window to stop.
echo.

".venv\Scripts\uvicorn.exe" main:app --host %APP_BIND_HOST% --port %APP_PORT%

popd
endlocal
