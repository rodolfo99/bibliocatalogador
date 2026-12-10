@echo off
setlocal
call "%~dp0compilar.bat" clientes %*
exit /b %errorlevel%
