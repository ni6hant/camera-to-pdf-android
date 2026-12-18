@echo off
rem Gradle wrapper entry point for this Windows workstation.
rem Prefers the locally extracted Gradle 8.11.1 distribution, then the
rem Gradle 8.10.2 installation in C:\Android\gradle, then PATH.
setlocal
cd /d "%~dp0"

set "JAVA_HOME=C:\PATH\jdk-21.0.10+7"
if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME="

if exist "C:\Android" set "ANDROID_HOME=C:\Android"
if exist "C:\Android" set "ANDROID_SDK_ROOT=C:\Android"

set "GRADLE_BIN="
for /d %%D in ("%USERPROFILE%\.gradle\wrapper\dists\gradle-8.11.1-bin\*") do (
  if exist "%%D\gradle-8.11.1\bin\gradle.bat" set "GRADLE_BIN=%%D\gradle-8.11.1\bin\gradle.bat"
)
if not defined GRADLE_BIN (
  if exist "C:\Android\gradle\8.10.2\gradle.bat" set "GRADLE_BIN=C:\Android\gradle\8.10.2\gradle.bat"
)
if not defined GRADLE_BIN (
  where gradle >nul 2>nul && set "GRADLE_BIN=gradle"
)
if not defined GRADLE_BIN (
  echo ERROR: No Gradle distribution found. Install Gradle or add one to %%USERPROFILE%%\.gradle\wrapper\dists.
  exit /b 1
)
call "%GRADLE_BIN%" %*
exit /b %ERRORLEVEL%
