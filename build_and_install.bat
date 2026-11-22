@echo off
rem ---------------------------------------------------------------------------
rem  Naruto-Mod - build and install
rem
rem  Builds the universal addon jar and copies it into the modpack, keeping the
rem  previously installed jar as *.bak. The dev client/server scripts are not
rem  touched.
rem
rem  Usage:
rem      build_and_install.bat              build offline, install, pause
rem      build_and_install.bat --no-pause   same without the final pause
rem
rem  NARUTO_ONLINE=1 disables --offline for the one run that has to download
rem  a new dependency.
rem ---------------------------------------------------------------------------

setlocal
title Naruto-Mod build ^& install
cd /d "%~dp0"

set "MODS=E:\Games\Minecraft\versions\Beyond Depth Ver13.0.0\mods"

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
	goto :fail
)

set "JAVA_HOME=%JDK17%"
set "PATH=%JDK17%\bin;%PATH%"

set "OFFLINE=--offline"
if /i "%NARUTO_ONLINE%"=="1" set "OFFLINE="

rem --- build -----------------------------------------------------------------
echo Using JDK: %JDK17%
echo Build mode : %OFFLINE%
echo.
echo [1/2] Building the addon ...
call gradlew.bat build %OFFLINE%
if errorlevel 1 goto :build_failed

rem --- find the freshest universal jar ---------------------------------------
set "JAR="
for /f "delims=" %%F in ('dir /b /a-d /o-d "build\libs\NarutoModAddon-*-universal.jar" 2^>nul') do (
	if not defined JAR set "JAR=%CD%\build\libs\%%F"
)
if not defined JAR (
	echo.
	echo [ERROR] build\libs\NarutoModAddon-*-universal.jar was not produced.
	echo         Check the Gradle output above.
	echo.
	goto :fail
)
for %%F in ("%JAR%") do set "JARNAME=%%~nxF"

if not exist "%MODS%" (
	echo.
	echo [ERROR] Modpack mods folder not found:
	echo         %MODS%
	echo.
	goto :fail
)

echo.
echo [2/2] Installing %JARNAME%
echo         -^> %MODS%

if exist "%MODS%\%JARNAME%" (
	copy /y "%MODS%\%JARNAME%" "%MODS%\%JARNAME%.bak" >nul
)
copy /y "%JAR%" "%MODS%\%JARNAME%" >nul
if errorlevel 1 goto :install_failed

rem Remove older addon jars so Forge does not load two versions at once.
for %%F in ("%MODS%\NarutoModAddon-*-universal.jar") do (
	if /i not "%%~fF"=="%MODS%\%JARNAME%" del /q "%%~fF"
)

echo.
echo Done: %JARNAME%
echo Backup of the previous jar: %JARNAME%.bak
echo.
goto :done

:build_failed
echo.
echo [ERROR] Gradle build failed.
if defined OFFLINE (
	echo   If a dependency is missing from the cache, run once with:
	echo       set NARUTO_ONLINE=1
	echo   and this script again ^(needs internet^).
)
echo.
goto :fail

:install_failed
echo.
echo [ERROR] Could not copy the jar into the mods folder.
echo         Is the game or another program holding it open?
echo.
goto :fail

:fail
if /i not "%~1"=="--no-pause" pause
exit /b 1

:done
if /i not "%~1"=="--no-pause" pause
exit /b 0

rem --- helpers ---------------------------------------------------------------
:is17
rem Returns 0 when %~1 looks like a JDK 17 (checks the "release" file, so no JVM
rem has to be spawned). The pattern is a regex on purpose: writing the literal
rem quote would unbalance the quoting and swallow the redirection.
if not exist "%~1\bin\java.exe" exit /b 1
findstr /r /c:"JAVA_VERSION=.17\." "%~1\release" >nul 2>&1
exit /b %ERRORLEVEL%
