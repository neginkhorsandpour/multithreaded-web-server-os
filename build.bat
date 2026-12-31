@echo off
setlocal
cd /d "%~dp0" || exit /b 1
if not exist build mkdir build
if exist build\*.class del /q build\*.class
javac -source 21 -target 21 -encoding UTF-8 -Xlint:all -d build src\*.java || exit /b 1
jar --create --file wserver.jar --main-class Main -C build . || exit /b 1
