@echo off
rem ---------------------------------------------------------------------------
rem  Naruto-Mod - first dev client run (online)
rem
rem  Same launcher as run-dev-client.bat, but WITHOUT --offline: the first run
rem  after adding a dependency (tools/add_dev_mod.py) has to resolve it from the
rem  repositories and put it into the Gradle cache. Once this run has started
rem  successfully, use run-dev-client.bat (offline) as usual.
rem
rem  Java does not read HTTP_PROXY/HTTPS_PROXY, so Gradle gets the proxy passed
rem  explicitly, taken from those variables. If they are not set, the script
rem  simply runs without proxy arguments.
rem
rem  Usage:
rem      run-dev-client-online.bat
rem      run-dev-client-online.bat --debug-jvm
rem ---------------------------------------------------------------------------

setlocal EnableExtensions EnableDelayedExpansion
title Naruto-Mod dev client (first online run)
cd /d "%~dp0"

rem --- locate a JDK 17 -------------------------------------------------------
set "JDK17="
if defined JAVA_HOME call :is17 "%JAVA_HOME%" && set "JDK17=%JAVA_HOME%"
if not defined JDK17 for /d %%D in ("C:\Program Files\Java\jdk-17*") do (
	if not defined JDK17 (
		call :is17 "%%~fD"
		if not errorlevel 1 set "JDK17=%%~fD"
	)
)
if not defined JDK17 for /d %%D in ("C:\Program Files\Eclipse Adoptium\jdk-17*") do (
	if not defined JDK17 (
		call :is17 "%%~fD"
		if not errorlevel 1 set "JDK17=%%~fD"
	)
)
if not defined JDK17 for /d %%D in ("%LOCALAPPDATA%\Programs\Eclipse Adoptium\jdk-17*") do (
	if not defined JDK17 (
		call :is17 "%%~fD"
		if not errorlevel 1 set "JDK17=%%~fD"
	)
)
if not defined JDK17 for /d %%D in ("C:\Program Files\Microsoft\jdk-17*") do (
	if not defined JDK17 (
		call :is17 "%%~fD"
		if not errorlevel 1 set "JDK17=%%~fD"
	)
)

if not defined JDK17 (
	echo.
	echo [ERROR] JDK 17 was not found.
	echo.
	echo   Gradle 8.1.1 in this project does not run on Java 18+ and JAVA_HOME
	echo   currently points to a newer JDK. Install a JDK 17, or point JAVA_HOME
	echo   at one, then run this script again.
	echo.
	pause
	exit /b 1
)

set "JAVA_HOME=%JDK17%"
set "PATH=%JDK17%\bin;%PATH%"

rem --- proxy from the environment -------------------------------------------
rem Gradle's JVM ignores HTTP_PROXY, so the host and port are read here and
rem passed with -D. A proxy value without a port is ignored.
set "PROXY_HOST="
set "PROXY_PORT="
set "PROXY=%HTTP_PROXY%"
if not defined PROXY set "PROXY=%HTTPS_PROXY%"
set "PROXY_ARGS="
if defined PROXY (
	set "PROXY=!PROXY:http://=!"
	set "PROXY=!PROXY:https://=!"
	for /f "tokens=1,2 delims=:" %%A in ("!PROXY!") do (
		set "PROXY_HOST=%%A"
		set "PROXY_PORT=%%B"
	)
)
if defined PROXY_HOST if defined PROXY_PORT (
	set "PROXY_ARGS=-Dhttp.proxyHost=!PROXY_HOST! -Dhttp.proxyPort=!PROXY_PORT! -Dhttps.proxyHost=!PROXY_HOST! -Dhttps.proxyPort=!PROXY_PORT!"
	echo Proxy       : !PROXY_HOST!:!PROXY_PORT!
) else (
	echo Proxy       : none
)

echo Using JDK   : %JDK17%
echo Build mode  : online ^(first run - dependencies will be downloaded^)
echo.

call gradlew.bat runClient !PROXY_ARGS! %*
set "CODE=%ERRORLEVEL%"

if not "%CODE%"=="0" (
	echo.
	echo Dev client exited with code %CODE%.
	echo   Check the Gradle output above: a failed download, a wrong proxy or a
	echo   version that does not exist for Forge 1.20.1 are the usual causes.
	pause
	exit /b %CODE%
)

echo.
echo First online run finished. From now on use the offline launcher:
echo     run-dev-client.bat
echo.

exit /b 0

rem --- helpers ---------------------------------------------------------------
:is17
rem Returns 0 when %~1 looks like a JDK 17 (checks the "release" file, so no JVM
rem has to be spawned). The pattern is a regex on purpose: writing the literal
rem quote would unbalance the quoting and swallow the redirection.
if not exist "%~1\bin\java.exe" exit /b 1
findstr /r /c:"JAVA_VERSION=.17\." "%~1\release" >nul 2>&1
exit /b %ERRORLEVEL%
