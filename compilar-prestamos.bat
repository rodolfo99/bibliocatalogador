@echo off
setlocal
call "%~dp0compilar.bat" prestamos %*
exit /b %errorlevel%
