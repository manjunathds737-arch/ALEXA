$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if(Test-Path "$env:ProgramFiles\Android\Android Studio\jbr") { $env:JAVA_HOME="$env:ProgramFiles\Android\Android Studio\jbr" }
if(!$env:ANDROID_HOME){$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"}
$base="https://services.gradle.org/distributions/gradle-8.9-bin.zip"
if(!(Test-Path ".tools\gradle-8.9\bin\gradle.bat")){
 New-Item -Force -ItemType Directory .tools | Out-Null
 Invoke-WebRequest -UseBasicParsing $base -OutFile .tools\gradle.zip
 $hash=(Invoke-RestMethod "$base.sha256").Trim()
 if((Get-FileHash .tools\gradle.zip).Hash -ne $hash){throw "Download verification failed"}
 Expand-Archive .tools\gradle.zip .tools -Force
}
& .\.tools\gradle-8.9\bin\gradle.bat assembleDebug
if($LASTEXITCODE -ne 0){throw "Build failed. Check Android SDK 35 and JDK 17 or 21."}
Copy-Item app\build\outputs\apk\debug\app-debug.apk Alexa.apk
Write-Host "Ready in $PSScriptRoot\Alexa.apk"
