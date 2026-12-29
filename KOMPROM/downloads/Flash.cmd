@echo off
setlocal
cd /d "%~dp0"
chcp 65001 >nul
set "PYTHONUTF8=1"
set "RUNTIME=%LOCALAPPDATA%\Programs\Python\Python312\python.exe"
if not exist "%RUNTIME%" goto other
"%RUNTIME%" -B flash.py
goto finish
:other
py -3 -B flash.py
:finish
pause
