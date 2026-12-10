@echo off
setlocal
call "%~dp0compilar.bat" adquisiciones %*
exit /b %errorlevel%
