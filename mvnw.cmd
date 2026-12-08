@echo off
where mvn >nul 2>nul
if %ERRORLEVEL% EQU 0 goto run_path_mvn
if exist "C:\Tools\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" goto run_local_mvn
if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" goto run_home_mvn
echo [BioQuest] Maven not found on PATH or C:\Tools\apache-maven-3.9.16-bin. Install Maven 3.9+ or set MAVEN_HOME.
exit /b 1

:run_path_mvn
call mvn %*
exit /b %ERRORLEVEL%

:run_local_mvn
call "C:\Tools\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%

:run_home_mvn
call "%MAVEN_HOME%\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%
