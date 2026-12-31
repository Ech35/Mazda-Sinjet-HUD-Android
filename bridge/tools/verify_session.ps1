# Run the production navigation receiver with Android API fixtures and a JVM JSON parser.
$ErrorActionPreference='Stop'
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17 installation' }
$b=Split-Path -Parent $PSScriptRoot
$j='app/src/main/java/cn/sinjet/hudbridge'
New-Item -ItemType Directory -Path "$b/build" -Force|Out-Null
$dependency="$b/build/android-json.jar"
if (!(Test-Path $dependency)){
  Invoke-WebRequest 'https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar' -OutFile $dependency
}
if ((Get-FileHash $dependency).Hash -ne 'DFB7BAE2F404CFE0B72B4D23944698CB716B7665171812A0A4D0F5926C0FAC79') { throw 'Unexpected test dependency hash' }
Push-Location $b;try{
$jar='build/android-json.jar'
$src=Get-ChildItem "$j/*.java" | Where-Object {$_.BaseName -in 'AmapAutoReceiver','HudProtocol','RouteStrip','RouteSession','BridgePrefs','TrafficParser','Guidance','LatestFrameQueue'}
$files=@($src.FullName)+@((Get-ChildItem tools/session-test -Filter '*.java' -Recurse).FullName)
& "$env:JAVA_HOME/bin/javac.exe" -cp $jar -encoding UTF-8 -d build/replay @files
if($LASTEXITCODE){throw "Compile failed"}
& "$env:JAVA_HOME/bin/java.exe" -cp "build/replay;$jar" cn.sinjet.hudbridge.SessionTest
if($LASTEXITCODE){throw "Test failed"}
}finally{Pop-Location}
