@echo off
setlocal
call "%~dp0compilar.bat" administracion %*
exit /b %errorlevel%
