@echo off
rem Enciende Mi Finca al Dia. Usa JAVA_HOME si existe; si no, el Java 21 de Android Studio.
cd /d "%~dp0"
if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
if not exist "%JAVA_HOME%\bin\javac.exe" (
  echo No encuentro un JDK en "%JAVA_HOME%". Instala Java 21 y define JAVA_HOME.
  exit /b 1
)
call "%~dp0mvnw.cmd" spring-boot:run
