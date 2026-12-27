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
$vehicleController = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\VehicleDataController.java') -Encoding UTF8 -Raw
$gradle = Get-Content -LiteralPath (Join-Path $root 'app\build.gradle') -Encoding UTF8 -Raw
$dashboard = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\DashboardActivity.java') -Encoding UTF8 -Raw
$dashboardView = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\DashboardView.java') -Encoding UTF8 -Raw
$navigationSnapshot = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\NavigationSnapshot.java') -Encoding UTF8 -Raw
$config = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\ConfigActivity.java') -Encoding UTF8 -Raw
$permissionCompat = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\PermissionCompat.java') -Encoding UTF8 -Raw
$prefs = Get-Content -LiteralPath (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\BridgePrefs.java') -Encoding UTF8 -Raw

foreach ($required in @('BLUETOOTH_SCAN', 'BLUETOOTH_CONNECT', 'ACCESS_FINE_LOCATION', 'FOREGROUND_SERVICE_CONNECTED_DEVICE')) {
    if (-not $manifest.Contains($required)) { throw "manifest missing $required" }
}
foreach ($required in @('BIND_QUICK_SETTINGS_TILE', 'android.service.quicksettings.action.QS_TILE', 'HudQuickTileService')) {
    if (-not $manifest.Contains($required)) { throw "manifest missing quick tile marker: $required" }
}
foreach ($required in @('BridgeService.isRunning()', 'BridgeService.ACTION_RELOAD', 'BridgeService.ACTION_STOP', 'Tile.STATE_ACTIVE', 'Tile.STATE_INACTIVE', 'R.drawable.ic_quick_tile', 'startForegroundService(service)', 'startActivityAndCollapse')) {
    if (-not $tile.Contains($required)) { throw "quick tile missing toggle marker: $required" }
}
if ($tile.Contains('PendingIntent.getForegroundService')) {
    throw 'quick tile must start the explicit bridge service, not a service PendingIntent'
}
foreach ($required in @('KEY_MANUAL_STOP', 'isServiceEnabled(', 'setServiceEnabled(')) {
    if (-not $prefs.Contains($required)) { throw "service preference missing marker: $required" }
}
foreach ($required in @('startForeground(NOTIFICATION_ID', 'onBind(Intent intent) { return null; }', 'BROADCAST_VEHICLE', 'ACTION_DASHBOARD_ON', 'ACTION_DASHBOARD_OFF', 'START_STICKY')) {
    if (-not $service.Contains($required)) { throw "1.5.0-style independent service missing marker: $required" }
}
foreach ($forbidden in @('AlarmManager', 'scheduleRestart(', 'LocalBinder', 'DashboardListener')) {
    if ($service.Contains($forbidden)) { throw "service still contains coupled/restart marker: $forbidden" }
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
foreach ($required in @('0000ff01-0000-1000-8000-00805f9b34fb',
                         'enableNextNotification(',
                         'addNotificationCandidate(notifyCharacteristic)',
                         'addNotificationCandidate(writeCharacteristic)',
                         'readCharacteristic(writeCharacteristic)',
                         'listener::onHudPayload')) {
    if (-not $ble.Contains($required)) { throw "BLE receive path missing $required" }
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
if (-not $latestQueue.Contains('(frame[3] & 0xFF) != 0x01')) {
    throw 'latest-state queue must be restricted to HUD navigation channel 0x01'
}
foreach ($required in @('applicationId "com.apple.android.music"', 'versionCode 25', 'versionName "0.6.0"')) {
    if (-not $gradle.Contains($required)) {
        throw "identity build configuration missing marker: $required"
    }
}
foreach ($required in @('THEME_AUTO', 'THEME_DAY', 'THEME_NIGHT',
                          'KEY_AMAP_NIGHT', 'effectiveNight(')) {
    if (-not $prefs.Contains($required)) { throw "theme preference missing marker: $required" }
}
foreach ($required in @('KEY_OVERSPEED_WARNING', 'KEY_OVERSPEED_THRESHOLD',
                         'isOverspeedWarningEnabled', 'overspeedThreshold(',
                         'sanitizeOverspeedThreshold')) {
    if (-not $prefs.Contains($required)) { throw "overspeed preference missing marker: $required" }
}
foreach ($required in @('requestDayNightState()', 'KEY_TYPE", 13030',
                         'state == 37 || state == 38', 'onAmapDayNight(state == 38)')) {
    if (-not $receiver.Contains($required)) { throw "AMap day/night receiver missing marker: $required" }
}
foreach ($required in @('BROADCAST_THEME', 'onAmapDayNight(boolean night)',
                         'BridgePrefs.recordAmapNight', 'broadcastThemeState()')) {
    if (-not $service.Contains($required)) { throw "theme service missing marker: $required" }
}
foreach ($required in @('setNightMode(boolean value)', 'BG_DAY', 'PANEL_DAY',
                         'RED_DAY', 'TEXT_DAY')) {
    if (-not $dashboardView.Contains($required)) { throw "dashboard palette missing marker: $required" }
}
foreach ($required in @('drawGaugePanel', 'drawSlimSegmentedMeter',
                         'final int count = 12', '×1000 RPM',
                         'Typeface.create("serif", Typeface.NORMAL)',
                         'rightSide ? 4.2f : -4.2f')) {
    if (-not $dashboardView.Contains($required)) { throw "side gauge redesign missing marker: $required" }
}
foreach ($required in @('handleDisplayInfo', 'handleDisplayTrafficLight',
                         'handleDisplayTmc', 'handleDisplayLanes',
                         '6_000L', 'pendingCruise', 'case 60073:',
                         'case 13011:', 'case 13012:')) {
    if (-not $receiver.Contains($required)) { throw "navigation display receiver missing marker: $required" }
}
foreach ($required in @('BROADCAST_NAVIGATION_DISPLAY',
                         'broadcastNavigationDisplay()',
                         'onNavigationDisplay(NavigationSnapshot snapshot)')) {
    if (-not $service.Contains($required)) { throw "navigation display service missing marker: $required" }
}
foreach ($required in @('MODE_IDLE', 'MODE_CRUISE', 'MODE_NAVI',
                         'laneIcons', 'tmcStatuses', 'cruiseLightCountdowns',
                         'void putInto(Intent out)', 'static NavigationSnapshot from(Intent in)')) {
    if (-not $navigationSnapshot.Contains($required)) { throw "navigation snapshot missing marker: $required" }
}
foreach ($required in @('drawNavigationInformation', 'drawNaviCard',
                          'drawCruiseCard', 'drawVehicleStatusBar',
                          'drawRouteProgress', 'drawLaneStrip',
                          'MAX_CENTER_CONTENT_SCALE = 1.15f',
                          'Math.min(layoutScale, MAX_CENTER_CONTENT_SCALE)',
                          'float summarySize = 20f * s',
                          'float summaryMaxWidth = dividerX - summaryGap - summaryLeft',
                          'float etaMaxWidth = summaryRight - dividerX - summaryGap')) {
    if (-not $dashboardView.Contains($required)) { throw "navigation dashboard missing marker: $required" }
}
foreach ($required in @('cachedLaneIcons', 'cachedLaneAdvised',
                         'applyCachedDisplayLanes',
                         'JSONArray info = jsonArray(root.opt("drive_way_info"))',
                         'JSONObject lane = jsonObject(info.opt(i))',
                         'jsonBoolean(root, "drive_way_enabled")')) {
    if (-not $receiver.Contains($required)) {
        throw "Navi-Link lane cache/parser missing marker: $required"
    }
}
if ($receiver -match 'case 10016:\s*clearLanes\(\);\s*clearDisplayLanes\(\)') {
    throw 'transient 10016 must not clear the independent dashboard lane cache'
}
foreach ($required in @('float laneTop = topRowBottom',
                         'float progressTop = hasLanes ? laneTop + 54f * s',
                         'float dividerWidth = 1f * u',
                         'c.drawRoundRect(box, 8f * u, 8f * u, paint)',
                         'drawBigDipper(c, card.centerX(), card.centerY(), u)')) {
    if (-not $dashboardView.Contains($required)) {
        throw "Navi-Link lane/idle layout missing marker: $required"
    }
}
foreach ($required in @('isOverspeedWarningActive()',
                         'border.inset(4f * u, 4f * u)',
                         'pulseAlpha(255, 51, 500L)',
                         'stroke.setStrokeWidth(crispStroke(3f * u))',
                         'navigation.currentSpeed > trigger',
                         'shouldBlinkTurnIcon()',
                         'pulseAlpha(255, 77, 500L)',
                         'return value < 500f',
                         'postDelayed(animationFrame, 50L)')) {
    if (-not $dashboardView.Contains($required)) {
        throw "Navi-Link warning animation missing marker: $required"
    }
}
foreach ($required in @('cameraCapsuleWidth', 'drawCameraTypeIcon',
                         'cameraIconName', 'case 13:', 'case 1015:',
                         'return "camera_byfoot"',
                         'String.valueOf(Math.max(0, navigation.cameraDistance))',
                         'paint.setFilterBitmap(true)')) {
    if (-not $dashboardView.Contains($required)) { throw "Navi-Link camera mapping missing marker: $required" }
}
foreach ($asset in @('camera_byfoot.png', 'camera_default.png',
                      'camera_light.png', 'camera_safe.png', 'camera_tail.png')) {
    $assetPath = Join-Path $root ('app\src\main\res\drawable-nodpi\' + $asset)
    if (-not (Test-Path -LiteralPath $assetPath)) { throw "camera asset missing: $asset" }
}
if ($dashboardView.Contains('drawCameraGlyph(')) {
    throw 'generic camera glyph must not replace Navi-Link camera type resources'
}
foreach ($required in @('trafficLightBitmap', 'trafficDirectionBitmap',
                         'navigationMarkerBitmap()',
                         'c.rotate(90f, iconBounds.centerX(), iconBounds.centerY())')) {
    if (-not $dashboardView.Contains($required)) {
        throw "Navi-Link traffic resource mapping missing marker: $required"
    }
}
foreach ($asset in @('light_red_01.png', 'light_gree_01.png',
                      'light_yellow_01.png', 'light_left.png',
                      'light_right.png', 'light_u_turn.png',
                      'light_straight.png', 'navigation_icon.png')) {
    $assetPath = Join-Path $root ('app\src\main\res\drawable-nodpi\' + $asset)
    if (-not (Test-Path -LiteralPath $assetPath)) {
        throw "Navi-Link traffic asset missing: $asset"
    }
}
foreach ($forbidden in @('drawAllTrafficBulbs(', 'drawDirectionArrow(')) {
    if ($dashboardView.Contains($forbidden)) {
        throw "hand-drawn traffic icon must not replace Navi-Link resource: $forbidden"
    }
}
if ($dashboardView.Contains('new LinearGradient(card.left, 0f, card.left + 30f * u')) {
    throw 'navigation information card must not restore the removed left red decoration'
}
foreach ($asset in @('nav_turn_2.png', 'nav_turn_20.png',
                      'lane_pdf_31.png', 'lane_pdf_62.png',
                      'lane_special_unknown.png')) {
    $assetPath = Join-Path $root ('app\src\main\res\drawable-nodpi\' + $asset)
    if (-not (Test-Path -LiteralPath $assetPath)) { throw "navigation asset missing: $asset" }
}
foreach ($required in @('日夜显示', '自动跟随', 'BridgePrefs.setThemeMode')) {
    if (-not $config.Contains($required)) { throw "theme settings missing marker: $required" }
}
foreach ($required in @('overspeedWarning = createSwitch()',
                         'overspeedThresholdChoice(',
                         'KEY_OVERSPEED_WARNING', 'KEY_OVERSPEED_THRESHOLD',
                         'int[] thresholds = {0, 10, 20, 30, 50}')) {
    if (-not $config.Contains($required)) { throw "overspeed settings missing marker: $required" }
}
if (-not $vehicleController.Contains('VehicleProtocol.appPage(0)')) {
    throw 'vehicle controller must activate page 0'
}
foreach ($required in @('MAX_PAGE_ATTEMPTS = 12',
                         'handler.postDelayed(pageTask, 250L)',
                         'HUD vehicle page 0 meter data received')) {
    if (-not $vehicleController.Contains($required)) {
        throw "vehicle controller missing page-0 recovery marker: $required"
    }
}
if ($vehicleController.Contains('VehicleProtocol.appPage(1)')) {
    throw 'vehicle controller must not switch to page 1'
}
if ($dashboard -match 'onPause\(\)\s*\{[^}]*setDashboardActive\(false\)') {
    throw 'dashboard must not stop vehicle data from onPause during Jovi projection'
}
if (-not $dashboard.Contains('Override protected void onStop()')) {
    throw 'dashboard must stop vehicle data when the page is no longer visible'
}
foreach ($required in @('PermissionCompat.hasHudScanPermissions', 'ACTION_DASHBOARD_ON', 'ACTION_DASHBOARD_OFF', 'new DashboardView(this, this)', 'registerBridgeUpdates()')) {
    if (-not $dashboard.Contains($required)) { throw "dashboard lifecycle missing marker: $required" }
}
foreach ($required in @('BridgeService.ACTION_RELOAD', 'KEY_VEHICLE_DASHBOARD', 'BridgeService.isRunning()')) {
    if (-not $dashboard.Contains($required)) { throw "dashboard/core-service separation missing marker: $required" }
}
foreach ($required in @('startBridge(BridgeService.ACTION_RELOAD', 'finishAndRemoveTask()', 'UI_EXIT_TO_BACKGROUND via 1.5.0 foreground-first flow')) {
    if (-not $dashboard.Contains($required)) { throw "foreground-first UI exit missing marker: $required" }
}
if ($dashboard.Contains('new BridgeHomePanel')) {
    throw 'dashboard must not place the light HUD management bar above vehicle data'
}
foreach ($required in @('drawHeader(canvas, w, u)', 'actions.onScanNow()',
                         'actions.onOpenSettings()', 'drawHudIndicator(c, w, u)')) {
    if (-not $dashboardView.Contains($required)) { throw "full-screen vehicle home missing marker: $required" }
}
foreach ($required in @('DESIGN_WIDTH = 800f',
                          'DESIGN_HEIGHT = 480f',
                          'drawScale = Math.min(surfaceWidth / DESIGN_WIDTH, surfaceHeight / DESIGN_HEIGHT)',
                          'drawOffsetX = (surfaceWidth - DESIGN_WIDTH * drawScale) / 2f',
                          'drawOffsetY = (surfaceHeight - DESIGN_HEIGHT * drawScale) / 2f',
                          'canvas.translate(drawOffsetX, drawOffsetY)',
                          'canvas.scale(drawScale, drawScale)',
                          'RectF stopwatch = new RectF(r.left + 3f * u',
                         'drawVehicleStatusBar(c, vehicleBar, u)',
                         'drawCompactMetric(c, contentLeft + contentWidth / 2f',
                         'vehicle.fuelPercent')) {
    if (-not $dashboardView.Contains($required)) { throw "800x480 dashboard layout missing marker: $required" }
}
foreach ($forbidden in @('drawScaleX', 'drawScaleY')) {
    if ($dashboardView.Contains($forbidden)) { throw "dashboard still contains non-uniform scale marker: $forbidden" }
}
foreach ($forbidden in @('drawFuelAndMileage(', 'drawMileageIcon(', 'vehicle.mileageKm + " km"')) {
    if ($dashboardView.Contains($forbidden)) { throw "dashboard still renders removed mileage layout: $forbidden" }
}
foreach ($required in @('saveAndStart()', 'startOnBoot', 'vehicleDashboard', 'stopBridge()')) {
    if (-not $config.Contains($required)) { throw "secondary settings page missing marker: $required" }
}
foreach ($required in @('closeSettings()',
                         'isTaskRoot()',
                         'SETTINGS_ROOT_EXIT_TO_BACKGROUND via foreground-first flow',
                         'finishSettingsTask()')) {
    if (-not $config.Contains($required)) { throw "notification settings exit fix missing marker: $required" }
}
foreach ($required in @('android:stopWithTask="false"', 'android:launchMode="singleTask"', 'android.service.quicksettings.ACTIVE_TILE')) {
    if (-not $manifest.Contains($required)) { throw "manifest missing bridge persistence marker: $required" }
}
if ($manifest.Contains('ServiceStarterActivity')) {
    throw 'manifest must use the proven direct tile-to-foreground-service path'
}
if ($manifest.Contains('BridgeRestartReceiver')) {
    throw 'manifest must not rely on a background Alarm/BroadcastReceiver foreground-service restart'
}
if ($manifest -match 'ACCESS_FINE_LOCATION"\s+android:maxSdkVersion') {
    throw 'precise location must remain requestable on the target iQOO/OriginOS device'
}
foreach ($required in @('hasNearbyDevices', 'hasFineLocation', 'hasHudScanPermissions', 'missingHudPermissionLabel')) {
    if (-not $permissionCompat.Contains($required)) { throw "permission policy missing marker: $required" }
}
if (Test-Path (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\GpsHeadingProvider.java')) {
    throw 'heading provider must be removed'
}
foreach ($forbidden in @('GpsHeadingProvider', 'onHeading(', 'onGpsState(', 'refreshHeadingProvider')) {
    if ($service.Contains($forbidden) -or $dashboard.Contains($forbidden)) {
        throw "heading lifecycle marker still present: $forbidden"
    }
}
foreach ($forbidden in @('drawCompassStrip(', 'setHeading(', 'COMPASS')) {
    if ($dashboardView.Contains($forbidden)) { throw "dashboard still contains heading UI: $forbidden" }
}
foreach ($required in @('clockRect.set(w * 0.205f, 0f, w * 0.795f, h)',
                         'new SimpleDateFormat("M月d日  EEE"',
                         'drawBitmapCenterInside(c, bitmap, target, paint)',
                         'String exit = ellipsize(navigation.exitName',
                         'float countSize = (compact ? 25f : 35f) * u')) {
    if (-not $dashboardView.Contains($required)) { throw "expanded clock layout missing marker: $required" }
}
foreach ($required in @('exitName', 'exitDirection', 'PREFIX + "exit_name"',
                         'PREFIX + "exit_direction"')) {
    if (-not $navigationSnapshot.Contains($required)) {
        throw "navigation exit display model missing marker: $required"
    }
}
if ($navigationSnapshot.Contains('SAPA_') -or $dashboardView.Contains('SAPA_')) {
    throw 'service-area distance must stay out of the dashboard model and renderer'
}
foreach ($forbidden in @('FOREGROUND_SERVICE_LOCATION', 'connectedDevice|location', 'hardware.location.gps')) {
    if ($manifest.Contains($forbidden)) { throw "manifest still contains heading-only capability: $forbidden" }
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

& (Join-Path $javaBin 'javac.exe') -encoding UTF-8 -d $queueTestOut `
    (Join-Path $root 'app\src\main\java\cn\sinjet\hudbridge\HudFrameDecoder.java') `
    (Join-Path $root 'tools\HudFrameDecoderHarness.java')
if ($LASTEXITCODE -ne 0) { throw 'HudFrameDecoder Java compilation failed' }
& (Join-Path $javaBin 'java.exe') -cp $queueTestOut cn.sinjet.hudbridge.HudFrameDecoderHarness
if ($LASTEXITCODE -ne 0) { throw 'HudFrameDecoder behavior test failed' }

Write-Output 'Protocol vectors and required source markers: PASS'
