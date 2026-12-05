@echo off
rem Lokalne budowanie (wymaga JDK 17+ w PATH). Wynik: build\dist\GlucoLED\GlucoLED.exe
setlocal
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes build\jar
dir /s /b src\*.java > build\sources.txt
javac --release 17 -encoding UTF-8 -d build\classes @build\sources.txt || goto :err
jar --create --file build\jar\GlucoLED.jar --main-class pl.radek.glucoled.App -C build\classes . || goto :err
jpackage --type app-image --name GlucoLED --input build\jar --main-jar GlucoLED.jar --main-class pl.radek.glucoled.App --dest build\dist --app-version 1.10.0 --vendor Radkozi || goto :err
echo.
echo Gotowe: build\dist\GlucoLED\GlucoLED.exe
goto :eof
:err
echo.
echo BLAD budowania - szczegoly powyzej.
exit /b 1
