@echo off
setlocal
call "%~dp0compilar.bat" servidor %*
exit /b %errorlevel%
