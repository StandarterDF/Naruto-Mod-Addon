@echo off
rem ---------------------------------------------------------------------------
rem  Publish a ready-made addon jar as a GitHub release.
rem
rem  Usage (from a terminal, or double-click):
rem      release.bat                      publish the version from version.txt
rem      release.bat 1.2.0                publish 1.2.0
rem      release.bat 1.2.0 -DryRun        show the plan, change nothing
rem      release.bat 1.2.0 -SkipPush      commit and tag locally, no network
rem
rem  The jar is NOT built here. Build it first (build_and_install.bat, or
rem  set IS_RELEASE=true and .\gradlew.bat build --offline), then run this.
rem ---------------------------------------------------------------------------

setlocal
title Naruto-Mod release
cd /d "%~dp0"

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\release.ps1" %*
if errorlevel 1 (
	echo.
	echo [ERROR] Release failed, see the messages above.
	echo.
	pause
	exit /b 1
)

exit /b 0
