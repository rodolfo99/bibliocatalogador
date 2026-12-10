@echo off
setlocal
call "%~dp0compilar.bat" analisis %*
exit /b %errorlevel%
