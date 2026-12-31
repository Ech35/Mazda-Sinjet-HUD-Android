# Compile the real link manager against a deterministic, radio-free BLE fixture.
$ErrorActionPreference="Stop"
Push-Location (Split-Path -Parent $PSScriptRoot)
try{
 $j='app/src/main/java/cn/sinjet/hudbridge'
 $files=@((Get-ChildItem "$j/*.java" | Where-Object {$_.BaseName -in 'BleHudClient','BridgePrefs','LatestFrameQueue','HudProtocol'}).FullName)
 $files+=@((Get-ChildItem tools/ble-test -Filter '*.java' -Recurse).FullName)
 $files+=@((Get-ChildItem tools/session-test -Filter '*.java' -Recurse | Where-Object {$_.BaseName -in 'Build','Looper','SystemClock','BridgeLog'}).FullName)
 New-Item -ItemType Directory -Force -Path build/ble-test | Out-Null
 & "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -d build/ble-test @files
 if($LASTEXITCODE){throw 'BLE fixture compilation failed'}
 & "$env:JAVA_HOME/bin/java.exe" -cp build/ble-test cn.sinjet.hudbridge.LinkTest
 if($LASTEXITCODE){throw 'BLE fixture failed'}
}finally{Pop-Location}
