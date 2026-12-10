@echo off
setlocal
call "%~dp0compilar.bat" inventario %*
exit /b %errorlevel%
