@echo off
setlocal
cd /d "%~dp0"
set "CSC=%SystemRoot%\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if not exist "%CSC%" set "CSC=%SystemRoot%\Microsoft.NET\Framework\v4.0.30319\csc.exe"
if not exist "%CSC%" (
 echo Microsoft .NET Framework 4 compiler not found.
 pause
 exit /b 1
)
"%CSC%" /nologo /target:winexe /out:HomeCast.exe /reference:System.Drawing.dll /reference:System.Windows.Forms.dll HomeCast.cs
if errorlevel 1 (
 pause
 exit /b 1
)
start "" "%~dp0HomeCast.exe"
