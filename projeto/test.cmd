@echo off
setlocal
pushd "%~dp0backend"
call "%~dp0backend\mvnw.cmd" -q clean test %*
set EXITCODE=%ERRORLEVEL%
popd
exit /b %EXITCODE%
