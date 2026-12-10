@echo off
setlocal
call "%~dp0compilar.bat" servicios %*
exit /b %errorlevel%
