@echo off
rem Runs the cases one by one: an error in one of them does not hide the others.
rem Usage: run.cmd [folder] [start of the names]. Without a folder, runs all of them.
setlocal
cd /d "%~dp0" || exit /b 1
set "TSHARK=%ProgramFiles%\Wireshark\tshark.exe"
if not exist "%TSHARK%" goto :missing
set "RESULTS=%~dp0results.txt"
set "FULL=%~dp0full.txt"
set "WIRESHARK_GENERIC_DISSECTOR_DIR=%~dp0work"
type nul > "%RESULTS%"
type nul > "%FULL%"
if "%~1"=="" (
  for %%S in (calculations language specifications constructs assemblies) do call :suite %%S ""
) else (
  call :suite "%~1" "%~2"
)
if exist work rmdir /s /q work
echo.
if exist results.zip del results.zip
tar -a -c -f results.zip results.txt full.txt
if exist results.zip (echo Done: send results.zip) else (echo Done: send results.txt)
pause
exit /b 0

:suite
set "SUITE=%~1"
for %%F in ("%SUITE%\%~2*.fdesc") do call :one "%%~nF"
exit /b 0

:missing
echo tshark was not found. Change the TSHARK line of run.cmd.
pause
exit /b 1

:one
echo %SUITE% %~1
if exist work rmdir /s /q work
mkdir work
copy /y "%SUITE%\%~1.fdesc" work\case.fdesc > nul
set "PROTOCOL=common.wsgd"
if exist "%SUITE%\%~1.wsgd" set "PROTOCOL=%SUITE%\%~1.wsgd"
copy /y "%PROTOCOL%" work\case.wsgd > nul
if exist "%SUITE%\%~1\" xcopy "%SUITE%\%~1" work /e /i /q /y > nul
set "CAPTURE=%SUITE%.pcap"
if exist "%SUITE%\%~1.pcap" set "CAPTURE=%SUITE%\%~1.pcap"
"%TSHARK%" -r "%CAPTURE%" -V > work\out.txt 2>&1
set "CODE=%ERRORLEVEL%"
>> "%RESULTS%" echo === %SUITE%/%~1
if not "%CODE%"=="0" >> "%RESULTS%" echo exit code: %CODE%
findstr /i /c:"v_" /c:"FATAL" /c:"error" /c:"NOT available" /c:"exist" /c:"unexpected" /c:"overflow" /c:"!=" /c:"Data (" work\out.txt | findstr /v /l /c:"v_header" /c:"[Expert" /c:"[v_" /c:"Severity" /c:"[field" /c:"[ERROR" >> "%RESULTS%"
>> "%FULL%" echo === %SUITE%/%~1
type work\out.txt >> "%FULL%"
call :trace "%CD%"
call :trace "%TEMP%"
call :trace "%USERPROFILE%\Documents"
call :trace "%USERPROFILE%\OneDrive\Documents"
call :trace "%APPDATA%\Wireshark"
exit /b 0

:trace
if exist "%~1\wireshark_generic_dissector_traces.txt" findstr /b "F" "%~1\wireshark_generic_dissector_traces.txt" | findstr /v /l /c:"get_P_decode_stream_frame" >> "%RESULTS%"
exit /b 0
