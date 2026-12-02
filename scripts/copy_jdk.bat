@echo off
set SRC=C:\Users\千尘眷恋\AppData\Local\Lithe\LanguageServers\jdk
set DST=D:\Android\jdk
if not exist "%DST%" (
    echo Copying JDK to %DST% ...
    robocopy "%SRC%" "%DST%" /E /NFL /NDL /NJH /NJS
)
"%DST%\bin\java.exe" -version
