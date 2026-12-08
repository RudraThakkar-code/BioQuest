@echo off
cd /d "%~dp0"
echo Compiling and starting BioQuest GATE BT 2027 Server on http://localhost:8080 ...
javac BioQuestServer.java
if %ERRORLEVEL% NEQ 0 (
    pause
    exit /b %ERRORLEVEL%
)
start "" "http://localhost:8080"
java BioQuestServer
pause
