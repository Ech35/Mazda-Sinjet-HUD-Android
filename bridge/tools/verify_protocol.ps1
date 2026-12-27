$ErrorActionPreference = 'Stop'

function Pack-HudFrame([byte[]]$Payload) {
    $frame = New-Object byte[] ($Payload.Length + 5)
    $frame[0] = 0xFF
    $frame[1] = 0x55
    $frame[2] = [byte]($Payload.Length + 1)
    $frame[3] = 0x01
    [Array]::Copy($Payload, 0, $frame, 4, $Payload.Length)
    $sum = 0
    for ($i = 2; $i -lt $Payload.Length + 4; $i++) {
        $sum += $frame[$i]
    }
    $frame[$frame.Length - 1] = [byte]($sum -band 0xFF)
    return $frame
}

function To-Hex([byte[]]$Bytes) {
    return -join ($Bytes | ForEach-Object { $_.ToString('X2') })
}

$navOn = To-Hex (Pack-HudFrame ([byte[]](0xE0, 0x01)))
if ($navOn -ne 'FF550301E001E5') {
    throw "navigation vector mismatch: $navOn"
}

$turn300 = To-Hex (Pack-HudFrame ([byte[]](0x00, 0x04, 0x2C, 0x01, 0x00, 0x00)))
if ($turn300 -ne 'FF55070100042C01000039') {
    throw "turn vector mismatch: $turn300"
}

$root = Split-Path -Parent $PSScriptRoot
$manifest = Get-Content -LiteralPath (Join-Path $root 'app\src\main\AndroidManifest.xml') -Encoding UTF8 -Raw
$receiver = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\AmapAutoReceiver.java') -Encoding UTF8 -Raw
$ble = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\BleHudClient.java') -Encoding UTF8 -Raw
$service = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\BridgeService.java') -Encoding UTF8 -Raw
$tile = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\HudQuickTileService.java') -Encoding UTF8 -Raw
$latestQueue = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\LatestFrameQueue.java') -Encoding UTF8 -Raw

foreach ($required in @('BLUETOOTH_SCAN', 'BLUETOOTH_CONNECT', 'ACCESS_FINE_LOCATION', 'FOREGROUND_SERVICE_CONNECTED_DEVICE')) {
    if (-not $manifest.Contains($required)) { throw "manifest missing $required" }
}
foreach ($required in @('BIND_QUICK_SETTINGS_TILE', 'android.service.quicksettings.action.QS_TILE', 'HudQuickTileService')) {
    if (-not $manifest.Contains($required)) { throw "manifest missing quick tile marker: $required" }
}
foreach ($required in @('BridgeService.isRunning()', 'BridgeService.ACTION_RELOAD', 'BridgeService.ACTION_STOP', 'Tile.STATE_ACTIVE', 'Tile.STATE_INACTIVE', 'R.drawable.ic_quick_tile')) {
    if (-not $tile.Contains($required)) { throw "quick tile missing toggle marker: $required" }
}
foreach ($required in @('STOP_FOREGROUND_REMOVE', 'manager.cancel(NOTIFICATION_ID)', 'removeForegroundNotification()')) {
    if (-not $service.Contains($required)) { throw "service missing notification removal marker: $required" }
}
foreach ($required in @('AUTONAVI_STANDARD_BROADCAST_SEND', '10001', '10019', '13012', 'EXTRA_DRIVE_WAY')) {
    if (-not $receiver.Contains($required)) { throw "receiver missing $required" }
}
if ($receiver.Contains('int target = number >= 1')) {
    throw '13012 lane array must not be reordered by drive_way_number'
}
foreach ($required in @('raw[i] = lane.optInt("drive_way_lane_Back_icon"',
                         'ext[i] = lane.optInt("drive_way_lane_Extended"',
                         'advised[i] = lane.optBoolean("trafficLaneAdvised"',
                         'extendedNew[i] = lane.optInt("trafficLaneExtendedNew"',
                         'laneType[i] = lane.optInt("trafficLaneType"')) {
    if (-not $receiver.Contains($required)) { throw "13012 lane order marker missing: $required" }
}
foreach ($required in @('0000ff02-0000-1000-8000-00805f9b34fb', '0000ffe2-0000-1000-8000-00805f9b34fb', 'Sinjet', 'FAWMazda', 'ChanganMazda')) {
    if (-not $ble.Contains($required)) { throw "BLE client missing $required" }
}

if ($service.Contains('amap.requestCurrentInfo()')) {
    throw 'Bridge service must not request 10062 directly'
}
if ($service.Contains('ble.start()')) {
    throw 'Bridge service must not start BLE before a valid AMap trigger'
}
if (([regex]::Matches($receiver, 'requestCurrentInfo\(\)')).Count -ne 2) {
    throw '10062 must have exactly one declaration and one call from onTransportReady'
}
foreach ($trigger in @('onAmapScanTrigger(10001', 'onAmapScanTrigger(10019', 'onAmapScanTrigger(13012')) {
    if (-not $receiver.Contains($trigger)) { throw "receiver missing scan trigger $trigger" }
}
foreach ($required in @('MAX_SCAN_ATTEMPTS = 12',
                         'RETRY_DELAY_MS = 5_000L',
                         'scanCycleActive',
                         'scanAttempt >= MAX_SCAN_ATTEMPTS',
                         'beginScanCycle()',
                         'finishScanCycle(')) {
    if (-not $ble.Contains($required)) { throw "BLE client missing finite scan-cycle marker: $required" }
}
foreach ($forbidden in @('AMAP_SCAN_DEBOUNCE_MS', 'RETRY_DELAYS_MS', 'void ensureConnection()')) {
    if ($ble.Contains($forbidden)) { throw "BLE client still contains obsolete retry marker: $forbidden" }
}
foreach ($forbidden in @('periodicCheck', 'ble.ensureConnection()')) {
    if ($service.Contains($forbidden)) { throw "Bridge service still contains periodic scan marker: $forbidden" }
}

foreach ($required in @('LatestFrameQueue writes',
                         'writes.offer(frame)',
                         'completeWrite(',
                         'WRITE_INTERVAL_MS = 16L',
                         'WRITE_INTERVAL_MS - elapsed')) {
    if (-not $ble.Contains($required)) { throw "BLE latest-state sender missing marker: $required" }
}
foreach ($required in @('isNavigationStop',
                         'removeNavigationFrames',
                         'isReplaceableNavigationCommand',
                         'case 0x00:',
                         'case 0x15:',
                         'case 0xE0:')) {
    if (-not $latestQueue.Contains($required)) { throw "latest-state queue missing marker: $required" }
}

$javaBin = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { Split-Path -Parent (Get-Command javac.exe).Source }
$queueTestOut = Join-Path $root 'build\queue-test'
New-Item -ItemType Directory -Force -Path $queueTestOut | Out-Null
& (Join-Path $javaBin 'javac.exe') -encoding UTF-8 -d $queueTestOut `
    (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\LatestFrameQueue.java') `
    (Join-Path $root 'tools\LatestFrameQueueHarness.java')
if ($LASTEXITCODE -ne 0) { throw 'LatestFrameQueue Java compilation failed' }
& (Join-Path $javaBin 'java.exe') -cp $queueTestOut cn.sinjet.hudbridge.LatestFrameQueueHarness
if ($LASTEXITCODE -ne 0) { throw 'LatestFrameQueue behavior test failed' }

Write-Output 'Protocol vectors and required source markers: PASS'
