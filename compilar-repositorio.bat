@echo off
setlocal
call "%~dp0compilar.bat" repositorio %*
exit /b %errorlevel%
