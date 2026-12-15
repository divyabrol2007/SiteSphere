@echo off
cd /d "%~dp0"
if not exist out mkdir out
javac -d out -cp "lib\mysql-connector-j-26.10.0.jar" src\*.java
if errorlevel 1 (
    echo Compilation failed!
    pause
    exit /b 1
)
java -Dstdout.encoding=UTF-8 -cp "out;lib\mysql-connector-j-26.10.0.jar" WebServer
pause
