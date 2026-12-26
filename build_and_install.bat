@echo off
rem ---------------------------------------------------------------------------
rem  Naruto-Mod - build and install
rem
rem  Builds the universal addon jar and copies it into every listed modpack,
rem  keeping the previously installed jar as *.bak. If a target modpack does
rem  not have the base mod (NarutoMod) or SekCLib yet, they are taken from
rem  LEGACY_MODS.
rem  The dev client/server scripts are not touched.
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

set "MODS_1=K:\Games\Minecraft\versions\Nomad Craft Epic Fight Beyond Ascension 3,10 nomad beyond\mods"
set "MODS_2=K:\Games\Minecraft\versions\Better MC [FORGE] BMC4 BMC4 [FORGE] 1.20.1 v62hf\mods"

rem Source pack that already has the base mod and SekCLib. Used only when the
rem target pack does not have them yet; nothing is ever overwritten from here.
set "LEGACY_MODS=E:\Games\Minecraft\versions\Beyond Depth Ver13.0.0\mods"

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

rem --- refuse to touch a running game ---------------------------------------
rem The game keeps the mod jar open. Replacing the file under a running instance makes the next
rem class load fail with NoClassDefFoundError (an anonymous class of a mixin was the first to be
rem fetched), which looks exactly like a mod bug. --force skips the check.
rem The check is written without a parenthesised block on purpose: %GAMERUNNING% inside ( ... )
rem would be expanded before the for runs and the guard would silently never fire.
echo %* | find /i "--force" >nul
if not errorlevel 1 goto :game_closed
for /f %%R in ('powershell -NoProfile -Command "if (Get-Process javaw -ErrorAction SilentlyContinue) { '1' } else { '0' }"') do set "GAMERUNNING=%%R"
if not "%GAMERUNNING%"=="1" goto :game_closed
echo.
echo [ERROR] A Java game window is running ^(javaw.exe^).
echo         Close Minecraft first: replacing the jar under a running instance
echo         breaks its class loading ^(NoClassDefFoundError on the next lazy load^).
echo         To override, run with --force.
echo.
goto :fail

:game_closed

rem --- build -----------------------------------------------------------------
echo Using JDK: %JDK17%
echo Build mode : %OFFLINE%
echo.
echo [1/3] Building the addon ...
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

echo.
echo [2/3] Installing into modpacks ...

set "INSTALLED=0"

call :install_pack "%MODS_1%"
call :install_pack "%MODS_2%"

if "%INSTALLED%"=="0" goto :install_failed

echo.
echo [3/3] Done: %JARNAME%
echo         Installed into %INSTALLED% modpack^(s^).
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
echo [ERROR] Could not install the jar into any modpack.
echo         Check that the mods folders exist and are not locked.
echo.
goto :fail

rem --- install into one modpack ----------------------------------------------
:install_pack
rem %~1 = path to the modpack's mods folder.
set "MODS=%~1"
echo.
echo         Target: %MODS%

if not exist "%MODS%" (
	echo         [WARN] Mods folder not found, skipping.
	exit /b 0
)

call :ensure_dependency "NarutoMod-1.20-1.8.1-universal.jar" "NarutoMod-*-universal*.jar"
call :ensure_dependency "SekCLib-1.20-1.0.2-universal.jar" "SekCLib-*-universal*.jar"

if exist "%MODS%\%JARNAME%" (
	copy /y "%MODS%\%JARNAME%" "%MODS%\%JARNAME%.bak" >nul
)
copy /y "%JAR%" "%MODS%\%JARNAME%" >nul
if errorlevel 1 (
	echo         [ERROR] Could not copy the jar ^(file held open?^).
	exit /b 1
)

rem Remove older addon jars so Forge does not load two versions at once.
for %%F in ("%MODS%\NarutoModAddon-*-universal.jar") do (
	if /i not "%%~fF"=="%MODS%\%JARNAME%" del /q "%%~fF"
)

echo         Installed. Previous jar kept as %JARNAME%.bak
set /a INSTALLED+=1
exit /b 0

:fail
if /i not "%~1"=="--no-pause" pause
exit /b 1

:done
if /i not "%~1"=="--no-pause" pause
exit /b 0

rem --- helpers ---------------------------------------------------------------
:ensure_dependency
rem %~1 = file name the modpack needs, %~2 = wildcard mask used to find it.
rem Never overwrites: an already installed (possibly newer) jar wins, and a
rem missing jar only produces a warning instead of failing the whole install.
set "DEPFOUND="
for /f "delims=" %%F in ('dir /b /a-d /o-d "%MODS%\%~2" 2^>nul') do (
	if not defined DEPFOUND set "DEPFOUND=%MODS%\%%F"
)
if defined DEPFOUND (
	echo         OK: "%DEPFOUND%"
	exit /b 0
)
set "DEPSRC="
for /f "delims=" %%F in ('dir /b /a-d /o-d "%LEGACY_MODS%\%~2" 2^>nul') do (
	if not defined DEPSRC set "DEPSRC=%LEGACY_MODS%\%%F"
)
if not defined DEPSRC (
	echo         [WARN] %~1 is missing in:
	echo                "%MODS%"
	echo                and was not found in:
	echo                "%LEGACY_MODS%"
	echo                Copy it there manually, the addon will not load without it.
	exit /b 0
)
copy /y "%DEPSRC%" "%MODS%\%~1" >nul
if exist "%MODS%\%~1" (
	echo         Copied: %~1
	exit /b 0
)
echo         [WARN] Could not copy %~1 from:
echo                "%DEPSRC%"
exit /b 0

:is17
rem Returns 0 when %~1 looks like a JDK 17 (checks the "release" file, so no JVM
rem has to be spawned). The pattern is a regex on purpose: writing the literal
rem quote would unbalance the quoting and swallow the redirection.
if not exist "%~1\bin\java.exe" exit /b 1
findstr /r /c:"JAVA_VERSION=.17\." "%~1\release" >nul 2>&1
exit /b %ERRORLEVEL%
