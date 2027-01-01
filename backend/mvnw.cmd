@echo off
setlocal
pushd "%~dp0"
if exist "%~dp0..\.tools\apache-maven-3.9.16\bin\mvn.cmd" (
  call "%~dp0..\.tools\apache-maven-3.9.16\bin\mvn.cmd" %*
) else (
  where mvn.cmd >nul 2>nul
  if errorlevel 1 (
    echo Install Apache Maven 3.9 and add its bin directory to PATH.
    popd
    exit /b 1
  )
  call mvn.cmd %*
)
set "MAVEN_EXIT=%ERRORLEVEL%"
popd
exit /b %MAVEN_EXIT%
