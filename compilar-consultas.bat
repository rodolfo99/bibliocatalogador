@echo off
setlocal
call "%~dp0compilar.bat" consultas %*
exit /b %errorlevel%
