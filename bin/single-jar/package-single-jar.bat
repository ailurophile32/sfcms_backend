@echo off
setlocal EnableExtensions
rem Inject frontend assets into the build output without changing application source files.
set "SCRIPT_DIR=%~dp0"
for %%I in ("%SCRIPT_DIR%..\..") do set "BACKEND_DIR=%%~fI"
for %%I in ("%BACKEND_DIR%\..\sfjzcms_ui") do set "FRONTEND_DIR=%%~fI"
set "FRONTEND_DIST=%FRONTEND_DIR%\dist"
set "SOURCE_JAR=%BACKEND_DIR%\liangyu-admin\target\liangyu-admin.jar"
set "RELEASE_DIR=%BACKEND_DIR%\release\single-jar"
set "OUTPUT_JAR=%RELEASE_DIR%\sfjzcms.jar"
set "TEMP_DIR=%TEMP%\sfjzcms-single-jar-%RANDOM%-%RANDOM%"

if not exist "%FRONTEND_DIR%\package.json" (
  echo [ERROR] Frontend repository not found: %FRONTEND_DIR%
  exit /b 1
)

if not exist "%BACKEND_DIR%\pom.xml" (
  echo [ERROR] Backend repository not found: %BACKEND_DIR%
  exit /b 1
)

where npm.cmd >nul 2>nul
if errorlevel 1 (
  echo [ERROR] npm.cmd was not found. Install Node.js 20 or later.
  exit /b 1
)

where mvn.cmd >nul 2>nul
if errorlevel 1 (
  where mvn >nul 2>nul
  if errorlevel 1 (
    echo [ERROR] Maven was not found.
    exit /b 1
  )
  set "MVN_CMD=mvn"
) else (
  set "MVN_CMD=mvn.cmd"
)

where jar.exe >nul 2>nul
if errorlevel 1 (
  echo [ERROR] JDK jar.exe was not found. JAVA_HOME must point to JDK 21.
  exit /b 1
)

echo [1/4] Building frontend...
pushd "%FRONTEND_DIR%"
if not exist "node_modules\.bin\max.cmd" (
  echo [INFO] node_modules is missing. Running npm ci first.
  call npm.cmd ci
  if errorlevel 1 goto :frontend_failed
)
call npm.cmd run build
if errorlevel 1 goto :frontend_failed
popd

if not exist "%FRONTEND_DIST%\index.html" (
  echo [ERROR] Frontend build finished without %FRONTEND_DIST%\index.html.
  exit /b 1
)

echo [2/4] Building executable backend Jar...
pushd "%BACKEND_DIR%"
call %MVN_CMD% -DskipTests clean package
if errorlevel 1 goto :backend_failed
popd

if not exist "%SOURCE_JAR%" (
  echo [ERROR] Backend Jar not found: %SOURCE_JAR%
  exit /b 1
)

echo [3/4] Injecting frontend dist into the Spring Boot Jar...
if not exist "%RELEASE_DIR%" mkdir "%RELEASE_DIR%"
copy /Y "%SOURCE_JAR%" "%OUTPUT_JAR%" >nul
if errorlevel 1 (
  echo [ERROR] Failed to copy the backend Jar to the release directory.
  exit /b 1
)

mkdir "%TEMP_DIR%\BOOT-INF\classes\static" >nul 2>nul
xcopy "%FRONTEND_DIST%\*" "%TEMP_DIR%\BOOT-INF\classes\static\" /E /I /Y >nul
if errorlevel 2 goto :inject_failed

jar.exe --update --file "%OUTPUT_JAR%" -C "%TEMP_DIR%" BOOT-INF/classes/static
if errorlevel 1 goto :inject_failed

jar.exe --list --file "%OUTPUT_JAR%" | findstr /X /C:"BOOT-INF/classes/static/index.html" >nul
if errorlevel 1 goto :verify_failed

copy /Y "%SCRIPT_DIR%start.bat" "%RELEASE_DIR%\start.bat" >nul
copy /Y "%SCRIPT_DIR%stop.bat" "%RELEASE_DIR%\stop.bat" >nul
copy /Y "%SCRIPT_DIR%app-control.ps1" "%RELEASE_DIR%\app-control.ps1" >nul

if exist "%TEMP_DIR%" rmdir /S /Q "%TEMP_DIR%"

echo [4/4] Package completed.
echo Release directory: %RELEASE_DIR%
echo Single Jar: %OUTPUT_JAR%
echo.
echo NOTE: The current application still relies on its existing /api reverse-proxy rules.
exit /b 0

:frontend_failed
popd
echo [ERROR] Frontend build failed.
exit /b 1

:backend_failed
popd
echo [ERROR] Backend build failed.
exit /b 1

:inject_failed
if exist "%TEMP_DIR%" rmdir /S /Q "%TEMP_DIR%"
echo [ERROR] Failed to inject frontend resources into the Jar.
exit /b 1

:verify_failed
if exist "%TEMP_DIR%" rmdir /S /Q "%TEMP_DIR%"
echo [ERROR] Jar verification failed: BOOT-INF/classes/static/index.html is missing.
exit /b 1
