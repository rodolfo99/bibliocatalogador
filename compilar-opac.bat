@echo off
setlocal
call "%~dp0compilar.bat" opac %*
exit /b %errorlevel%
