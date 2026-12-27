package cn.sinjet.hudbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Page-0-only landscape dashboard designed for a small Mazda centre display. */
@android.annotation.SuppressLint("ViewConstructor")
final class DashboardView extends View {
    interface Actions {
        void onOpenSettings();
        void onScanNow();
    }

    private static final int BG_NIGHT = Color.rgb(5, 5, 7);
    private static final int PANEL_NIGHT = Color.rgb(15, 15, 18);
    private static final int PANEL_LIGHT_NIGHT = Color.rgb(34, 34, 39);
    private static final int RED_NIGHT = Color.rgb(174, 17, 44);
    private static final int RED_BRIGHT_NIGHT = Color.rgb(241, 40, 70);
    private static final int TEXT_NIGHT = Color.rgb(245, 245, 247);
    private static final int SECONDARY_NIGHT = Color.rgb(166, 166, 175);
    private static final int GREEN_NIGHT = Color.rgb(69, 214, 121);

    private static final int BG_DAY = Color.rgb(232, 235, 238);
    private static final int PANEL_DAY = Color.rgb(250, 251, 252);
    private static final int PANEL_LIGHT_DAY = Color.rgb(207, 212, 218);
    private static final int RED_DAY = Color.rgb(154, 16, 38);
    private static final int RED_BRIGHT_DAY = Color.rgb(205, 24, 52);
    private static final int TEXT_DAY = Color.rgb(24, 27, 31);
    private static final int SECONDARY_DAY = Color.rgb(91, 98, 107);
    private static final int GREEN_DAY = Color.rgb(22, 153, 90);
    /** Jovi ultimately maps the app surface to the Axela centre display. */
    private static final float DESIGN_WIDTH = 800f;
    private static final float DESIGN_HEIGHT = 480f;
    /** Retain the visual density of the existing 960-wide design at 800 x 480. */
    private static final float DESIGN_UNIT = DESIGN_WIDTH / 960f;
    /** Keep Navi-Link content readable without letting it overwhelm the centre card. */
    private static final float MAX_CENTER_CONTENT_SCALE = 1.15f;
    /** Small text below this size becomes soft after Jovi scales it to 800 x 480. */
    private static final float MIN_PROJECTED_TEXT_PX = 14f;

    private final Actions actions;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF settingsHit = new RectF();
    private final RectF scanHit = new RectF();
    private final RectF clockRect = new RectF();
    private final RectF leftGaugeRect = new RectF();
    private final RectF rightGaugeRect = new RectF();
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm", Locale.CHINA);
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("M月d日  EEE", Locale.CHINA);
    private VehicleSnapshot vehicle = VehicleSnapshot.empty();
    private NavigationSnapshot navigation = NavigationSnapshot.idle();
    private String hudState = "等待导航广播";
    private boolean hudReady;
    private boolean active;
    private boolean embedded;
    private boolean nightMode = true;
    private boolean overspeedWarningEnabled = true;
    private int overspeedThreshold;
    private boolean animationFrameScheduled;
    private int bgColor = BG_NIGHT;
    private int panelColor = PANEL_NIGHT;
    private int panelLightColor = PANEL_LIGHT_NIGHT;
    private int redColor = RED_NIGHT;
    private int redBrightColor = RED_BRIGHT_NIGHT;
    private int textColor = TEXT_NIGHT;
    private int secondaryColor = SECONDARY_NIGHT;
    private int greenColor = GREEN_NIGHT;
    private float drawScale = 1f;
    private float drawOffsetX;
    private float drawOffsetY;
    private final SparseArray<Bitmap> turnBitmaps = new SparseArray<>();
    private final SparseArray<Bitmap> laneBitmaps = new SparseArray<>();
    private final SparseArray<Bitmap> cameraBitmaps = new SparseArray<>();
    private final SparseArray<Bitmap> trafficLightBitmaps = new SparseArray<>();
    private Bitmap navigationMarkerBitmap;

    private final Runnable animationFrame = new Runnable() {
        @Override public void run() {
            animationFrameScheduled = false;
            if (active) invalidate();
        }
    };

    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            if (!active) return;
            invalidate();
            postDelayed(this, 1_000L);
        }
    };

    DashboardView(Context context, Actions actions) {
        this(context, actions, false);
    }

    DashboardView(Context context, Actions actions, boolean embedded) {
        super(context);
        this.actions = actions;
        this.embedded = embedded;
        setNightMode(BridgePrefs.effectiveNight(context));
        reloadDisplayPreferences();
        setFocusable(!embedded);
        // Jovi captures the canvas and encodes it again for the head unit. Keep
        // glyph rasterisation on whole pixels so that this second pass does not
        // turn fractional edges into a visible double outline at 800 x 480.
        paint.setHinting(Paint.HINTING_ON);
        paint.setSubpixelText(false);
        paint.setLinearText(false);
        paint.setDither(false);
        paint.setFilterBitmap(true);
        stroke.setDither(false);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void setEmbedded(boolean value) {
        embedded = value;
        setFocusable(!value);
        if (value) {
            settingsHit.setEmpty();
            scanHit.setEmpty();
        }
        invalidate();
    }

    void setActive(boolean value) {
        active = value;
        removeCallbacks(clockTick);
        if (value) {
            reloadDisplayPreferences();
            post(clockTick);
        } else {
            removeCallbacks(animationFrame);
            animationFrameScheduled = false;
        }
    }

    void reloadDisplayPreferences() {
        overspeedWarningEnabled = BridgePrefs.isOverspeedWarningEnabled(getContext());
        overspeedThreshold = BridgePrefs.overspeedThreshold(getContext());
        invalidate();
    }

    void setNightMode(boolean value) {
        nightMode = value;
        bgColor = value ? BG_NIGHT : BG_DAY;
        panelColor = value ? PANEL_NIGHT : PANEL_DAY;
        panelLightColor = value ? PANEL_LIGHT_NIGHT : PANEL_LIGHT_DAY;
        redColor = value ? RED_NIGHT : RED_DAY;
        redBrightColor = value ? RED_BRIGHT_NIGHT : RED_BRIGHT_DAY;
        textColor = value ? TEXT_NIGHT : TEXT_DAY;
        secondaryColor = value ? SECONDARY_NIGHT : SECONDARY_DAY;
        greenColor = value ? GREEN_NIGHT : GREEN_DAY;
        setBackgroundColor(bgColor);
        invalidate();
    }

    void setVehicleSnapshot(VehicleSnapshot value) {
        vehicle = value == null ? VehicleSnapshot.empty() : value;
        invalidate();
    }

    void setNavigationSnapshot(NavigationSnapshot value) {
        navigation = value == null ? NavigationSnapshot.idle() : value.copy();
        invalidate();
    }

    void setHudState(String state, boolean ready) {
        hudState = state == null || state.isEmpty() ? "HUD 准备中" : state;
        hudReady = ready;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float surfaceWidth = getWidth();
        float surfaceHeight = getHeight();
        if (surfaceWidth <= 0 || surfaceHeight <= 0) return;
        drawScale = Math.min(surfaceWidth / DESIGN_WIDTH, surfaceHeight / DESIGN_HEIGHT);
        drawOffsetX = (surfaceWidth - DESIGN_WIDTH * drawScale) / 2f;
        drawOffsetY = (surfaceHeight - DESIGN_HEIGHT * drawScale) / 2f;
        // Explicit opaque clear also protects virtual-display surfaces which
        // may preserve the previous buffer between projected frames.
        canvas.drawColor(bgColor);
        int save = canvas.save();
        // Preserve the 5:3 car-display geometry on every phone/Jovi surface.
        // Independent X/Y scaling made circles, glyphs and Navi-Link assets
        // visibly wider on 16:9 and 20:9 projection surfaces.
        canvas.translate(drawOffsetX, drawOffsetY);
        canvas.scale(drawScale, drawScale);
        float w = DESIGN_WIDTH;
        float h = DESIGN_HEIGHT;
        float u = DESIGN_UNIT;
        drawBackground(canvas, w, h);
        if (embedded) {
            settingsHit.setEmpty();
            scanHit.setEmpty();
            clockRect.set(w * 0.205f, 0f, w * 0.795f, h);
            leftGaugeRect.set(34f * u, h * 0.09f, w * 0.19f, h * 0.94f);
            rightGaugeRect.set(w * 0.81f, h * 0.09f, w - 34f * u, h * 0.94f);
            drawHudIndicator(canvas, w, u);
        } else {
            drawHeader(canvas, w, u);
            clockRect.set(w * 0.205f, 0f, w * 0.795f, h);
            leftGaugeRect.set(48f * u, h * 0.205f, w * 0.19f, h * 0.90f);
            rightGaugeRect.set(w * 0.81f, h * 0.205f, w - 48f * u, h * 0.90f);
        }
        drawClockPanel(canvas, clockRect, u);
        drawVerticalGauge(canvas, leftGaugeRect, vehicle.speedKph, 240, false, u);
        drawVerticalGauge(canvas, rightGaugeRect, vehicle.rpm, 8000, true, u);
        canvas.restoreToCount(save);
    }

    private void drawBackground(Canvas c, float w, float h) {
        if (!nightMode) {
            paint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{Color.rgb(210, 215, 220), Color.rgb(239, 242, 244),
                            Color.rgb(249, 250, 251), Color.rgb(239, 242, 244),
                            Color.rgb(208, 213, 218)},
                    new float[]{0f, 0.28f, 0.50f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.43f, w * 0.58f,
                    new int[]{Color.argb(28, 174, 17, 44), Color.argb(10, 154, 16, 38),
                            Color.TRANSPARENT},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{Color.argb(36, 64, 68, 74), Color.TRANSPARENT,
                            Color.TRANSPARENT, Color.argb(36, 64, 68, 74)},
                    new float[]{0f, 0.22f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            return;
        }
        paint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{Color.rgb(20, 4, 9), Color.rgb(7, 7, 10),
                        Color.rgb(5, 5, 7), Color.rgb(7, 7, 10), Color.rgb(18, 4, 8)},
                new float[]{0f, 0.28f, 0.50f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(new RadialGradient(
                w * 0.5f, h * 0.43f, w * 0.56f,
                new int[]{Color.argb(48, 148, 13, 40), Color.argb(18, 92, 8, 28),
                        Color.TRANSPARENT},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{Color.argb(92, 0, 0, 0), Color.TRANSPARENT,
                        Color.TRANSPARENT, Color.argb(92, 0, 0, 0)},
                new float[]{0f, 0.25f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    private void drawHeader(Canvas c, float w, float u) {
        float top = 14f * u;
        float button = 48f * u;
        settingsHit.set(20f * u, top, 20f * u + button, top + button);
        scanHit.set(78f * u, top, 78f * u + button, top + button);
        drawRoundPanel(c, settingsHit, panelColor, 15f * u);
        drawGear(c, settingsHit.centerX(), settingsHit.centerY(), 13f * u);
        drawRoundPanel(c, scanHit, panelColor, 15f * u);
        drawRadar(c, scanHit.centerX(), scanHit.centerY(), 14f * u);
        drawHudIndicator(c, w, u);
    }

    private void drawHudIndicator(Canvas c, float w, float u) {
        String state = hudState == null ? "" : hudState.toLowerCase(Locale.ROOT);
        int color;
        if (hudReady) {
            color = greenColor;
        } else if (state.contains("权限") || state.contains("失败")
                || state.contains("错误") || state.contains("未开启")) {
            color = redBrightColor;
        } else if (state.contains("扫描") || state.contains("连接")
                || state.contains("重试") || state.contains("准备")) {
            color = Color.rgb(238, 174, 34);
        } else {
            color = secondaryColor;
        }
        float cx = w - 34f * u;
        float cy = 38f * u;
        paint.setColor(Color.argb(42, Color.red(color), Color.green(color), Color.blue(color)));
        c.drawCircle(cx, cy, 11f * u, paint);
        paint.setColor(color);
        c.drawCircle(cx, cy, 5f * u, paint);
    }

    private void drawClockPanel(Canvas c, RectF r, float u) {
        Calendar calendar = Calendar.getInstance();
        Date now = calendar.getTime();
        int second = calendar.get(Calendar.SECOND);
        float cx = r.centerX();

        // The time/date header stays outside the stopwatch perimeter, matching
        // the proportions of the actual 800 x 480 projection supplied by the user.
        text(c, clockFormat.format(now), cx, r.top + 52f * u, 43f * u,
                textColor, Paint.Align.CENTER, Typeface.NORMAL);
        text(c, dateFormat.format(now), cx, r.top + 76f * u, 16f * u,
                secondaryColor, Paint.Align.CENTER, Typeface.NORMAL);
        stroke.setColor(redColor);
        stroke.setStrokeWidth(crispStroke(1.4f * u));
        c.drawLine(cx - 135f * u, r.top + 50f * u,
                cx - 75f * u, r.top + 50f * u, stroke);
        c.drawLine(cx + 75f * u, r.top + 50f * u,
                cx + 135f * u, r.top + 50f * u, stroke);

        RectF stopwatch = new RectF(r.left + 3f * u, r.top + 94f * u,
                r.right - 3f * u, r.bottom - 100f * u);
        paint.setShader(new LinearGradient(stopwatch.left, stopwatch.top,
                stopwatch.right, stopwatch.bottom,
                nightMode
                        ? new int[]{Color.rgb(20, 8, 12), Color.rgb(9, 9, 12),
                                Color.rgb(7, 7, 10)}
                        : new int[]{Color.rgb(255, 255, 255), Color.rgb(246, 248, 249),
                                Color.rgb(231, 235, 238)},
                new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(stopwatch, 22f * u, 22f * u, paint);
        paint.setShader(null);
        stroke.setStrokeWidth(crispStroke(1.2f * u));
        stroke.setColor(nightMode ? Color.rgb(72, 72, 79) : Color.rgb(184, 190, 196));
        c.drawRoundRect(stopwatch, 22f * u, 22f * u, stroke);
        stroke.setShader(new LinearGradient(
                stopwatch.left, 0f, stopwatch.right, 0f,
                new int[]{Color.TRANSPARENT, redColor, redBrightColor, redColor,
                        Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP));
        stroke.setStrokeWidth(crispStroke(2f * u));
        c.drawLine(stopwatch.left + 28f * u, stopwatch.top + 1.5f * u,
                stopwatch.right - 28f * u, stopwatch.top + 1.5f * u, stroke);
        stroke.setShader(null);
        drawSecondTicks(c, stopwatch, second, u);

        RectF information = new RectF(stopwatch.left + 16f * u,
                stopwatch.top + 16f * u, stopwatch.right - 16f * u,
                stopwatch.bottom - 16f * u);
        drawNavigationInformation(c, information, u);

        // Gear and vehicle metrics are a separate strip below the stopwatch.
        RectF vehicleBar = new RectF(r.left + 3f * u, stopwatch.bottom + 15f * u,
                r.right - 3f * u, r.bottom - 14f * u);
        drawVehicleStatusBar(c, vehicleBar, u);
    }

    private void drawNavigationInformation(Canvas c, RectF card, float u) {
        int cardColor = nightMode ? Color.rgb(15, 16, 20) : Color.rgb(250, 251, 252);
        drawRoundPanel(c, card, cardColor, 17f * u);

        if (navigation.mode == NavigationSnapshot.MODE_NAVI) {
            drawNaviCard(c, card, u);
        } else if (navigation.mode == NavigationSnapshot.MODE_CRUISE) {
            drawCruiseCard(c, card, u);
        } else {
            drawIdleNavigationCard(c, card, u);
        }

        // The warning belongs to the inner navigation window. Inset it far
        // enough that its 3-unit stroke cannot touch the stopwatch second dots.
        if (isOverspeedWarningActive()) {
            drawOverspeedBorder(c, card, u);
        }
    }

    private void drawNaviCard(Canvas c, RectF card, float u) {
        // Navi-Link's normal window is 320 dp wide. Derive every navigation
        // component from that same base so the light, lane and icon proportions
        // stay faithful when the centre card is projected at 800 x 480.
        float layoutScale = card.width() / 320f;
        float s = Math.min(layoutScale, MAX_CENTER_CONTENT_SCALE);
        float topRowBottom = card.top + 100f * layoutScale;
        float topContentOffset = (100f * layoutScale - 100f * s) / 2f;
        float topContent = card.top + topContentOffset;
        RectF iconBox = new RectF(card.left + 10f * s, topContent + 10f * s,
                card.left + 70f * s, topContent + 90f * s);
        paint.setColor(nightMode ? Color.rgb(0, 116, 91) : Color.rgb(0, 137, 105));
        c.drawRoundRect(iconBox, 8f * s, 8f * s, paint);
        RectF turnContent = new RectF(iconBox);
        if (!navigation.exitName.isEmpty()) turnContent.bottom -= 21f * s;
        drawTurnIcon(c, navigation.turnIcon, turnContent, s);
        if (!navigation.exitName.isEmpty()) {
            String exit = ellipsize(navigation.exitName, iconBox.width() - 8f * s,
                    14f * s, Typeface.BOLD);
            text(c, exit, iconBox.centerX(), iconBox.bottom - 5f * s, 14f * s,
                    Color.WHITE, Paint.Align.CENTER, Typeface.BOLD);
        }

        String distance = navigation.segmentDistance;
        String distanceNumber = distanceNumber(distance);
        String distanceUnit = distanceUnit(distance);
        float infoX = card.left + 80f * s;
        float numberBaseline = topContent + 45f * s;
        float numberSize = 36f * s;
        text(c, distanceNumber, infoX, numberBaseline, numberSize,
                textColor, Paint.Align.LEFT, Typeface.BOLD);
        float numberWidth = measureText(distanceNumber, numberSize, Typeface.BOLD);
        text(c, distanceUnit + "进", infoX + numberWidth + 4f * s, numberBaseline,
                18f * s, textColor, Paint.Align.LEFT, Typeface.NORMAL);

        boolean showLiveLight = navigation.trafficLightCountdown > 0;
        boolean showCamera = !showLiveLight && navigation.cameraDistance > 0;
        float roadRight = navigation.remainTrafficLights > 0
                ? card.right - 92f * s : card.right - 5f * s;
        String roadName = firstNonEmpty(navigation.exitDirection, navigation.nextRoadName);
        String road = ellipsize(roadName,
                roadRight - infoX, 22f * s, Typeface.BOLD);
        text(c, road, infoX, topContent + 86f * s, 22f * s,
                textColor, Paint.Align.LEFT, Typeface.BOLD);

        if (showLiveLight) {
            RectF light = new RectF(card.right - 115f * s, topContent + 5f * s,
                    card.right - 5f * s, topContent + 55f * s);
            drawTrafficLightCapsule(c, light, navigation.trafficLightStatus,
                    navigation.trafficLightDirection, navigation.trafficLightCountdown,
                    true, false, s);
        } else if (showCamera) {
            float cameraWidth = cameraCapsuleWidth(s);
            RectF camera = new RectF(card.right - 5f * s - cameraWidth,
                    topContent + 5f * s,
                    card.right - 5f * s, topContent + 55f * s);
            drawCameraCapsule(c, camera, s);
        }
        if (navigation.remainTrafficLights > 0) {
            drawRemainingLights(c, card.right - 5f * s, topContent + 76f * s,
                    navigation.remainTrafficLights, s);
        }

        // Navi-Link normal window places the 50dp lane component immediately
        // after the 100dp guidance row and directly above the TMC bar.
        float laneTop = topRowBottom;
        boolean hasLanes = navigation.laneIcons.length > 0;
        if (hasLanes) {
            RectF lanes = new RectF(card.left + 10f * s, laneTop,
                    card.right - 10f * s, laneTop + 50f * s);
            drawLaneStrip(c, lanes, navigation.laneIcons, navigation.laneAdvised, s);
        }

        float progressTop = hasLanes ? laneTop + 54f * s
                : topRowBottom + 4f * s;
        drawRouteProgress(c, new RectF(card.left, progressTop,
                card.right, progressTop + 10f * layoutScale), layoutScale);

        String summary = joinSummary(navigation.routeRemainDistance,
                navigation.routeRemainTime);
        float summarySize = 20f * s;
        float summaryY = card.bottom - 8f * layoutScale;
        float summaryPadding = 10f * s;
        float summaryGap = 12f * s;
        float dividerX = card.centerX();
        float summaryLeft = card.left + summaryPadding;
        float summaryRight = card.right - summaryPadding;
        float summaryMaxWidth = dividerX - summaryGap - summaryLeft;
        float etaMaxWidth = summaryRight - dividerX - summaryGap;
        text(c, ellipsize(summary, summaryMaxWidth, summarySize, Typeface.BOLD),
                summaryLeft, summaryY, summarySize,
                textColor, Paint.Align.LEFT, Typeface.BOLD);
        if (!navigation.etaText.isEmpty()) {
            stroke.setColor(nightMode ? Color.rgb(92, 94, 101) : Color.rgb(164, 169, 175));
            stroke.setStrokeWidth(crispStroke(1f * s));
            c.drawLine(dividerX, summaryY - 16f * s,
                    dividerX, summaryY + 1f * s, stroke);
            text(c, ellipsize(navigation.etaText, etaMaxWidth,
                            summarySize, Typeface.BOLD),
                    summaryRight, summaryY, summarySize,
                    textColor, Paint.Align.RIGHT, Typeface.BOLD);
        }
    }

    private void drawCruiseCard(Canvas c, RectF card, float u) {
        // Navi-Link cruise window: first row is speed, road and camera; traffic
        // lights form the second row and lanes follow underneath.
        float layoutScale = card.width() / 320f;
        float s = Math.min(layoutScale, MAX_CENTER_CONTENT_SCALE);
        float firstRowOffset = (50f * layoutScale - 50f * s) / 2f;
        float speedX = card.left + 10f * s;
        text(c, String.valueOf(Math.max(0, navigation.currentSpeed)), speedX,
                card.top + firstRowOffset + 43f * s, 40f * s,
                textColor, Paint.Align.LEFT, Typeface.BOLD);

        float roadX = card.left + 72f * s;
        float roadRight = card.right - 10f * s;
        if (navigation.cameraDistance > 0) {
            float cameraWidth = cameraCapsuleWidth(s);
            roadRight -= cameraWidth + 5f * s;
            RectF camera = new RectF(card.right - 5f * s - cameraWidth,
                    card.top + firstRowOffset + 5f * s,
                    card.right - 5f * s, card.top + firstRowOffset + 50f * s);
            drawCameraCapsule(c, camera, s);
        }
        String road = ellipsize(firstNonEmpty(navigation.currentRoadName, "未知道路"),
                roadRight - roadX, 22f * s, Typeface.BOLD);
        text(c, road, roadX, card.top + firstRowOffset + 37f * s, 22f * s,
                textColor, Paint.Align.LEFT, Typeface.BOLD);

        boolean hasLights = hasActiveCruiseLights();
        float lightsTop = card.top + 56f * layoutScale;
        if (hasLights) {
            drawCruiseTrafficLights(c, card, lightsTop, s);
        }
        if (navigation.laneIcons.length > 0) {
            float laneSlotTop = card.top + (hasLights ? 107f : 56f) * layoutScale;
            float laneTop = laneSlotTop + (50f * layoutScale - 50f * s) / 2f;
            RectF lanes = new RectF(card.left + 10f * s, laneTop,
                    card.right - 10f * s, laneTop + 50f * s);
            drawLaneStrip(c, lanes, navigation.laneIcons, navigation.laneAdvised, s);
        }

        if (!hasLights && navigation.laneIcons.length == 0) {
            drawRoadPulse(c, card.centerX(), card.top + 122f * layoutScale, s);
        }
    }

    private void drawIdleNavigationCard(Canvas c, RectF card, float u) {
        drawBigDipper(c, card.centerX(), card.centerY(), u);
    }

    private void drawVehicleStatusBar(Canvas c, RectF bar, float u) {
        drawRoundPanel(c, bar, nightMode ? Color.rgb(18, 19, 23) : Color.rgb(255, 255, 255),
                15f * u);
        float gearCx = bar.left + 35f * u;
        paint.setColor(redBrightColor);
        c.drawCircle(gearCx, bar.centerY(), 23f * u, paint);
        centeredText(c, vehicle.gearText(), gearCx, bar.centerY(), 27f * u,
                Color.WHITE, Typeface.BOLD);

        float contentLeft = bar.left + 77f * u;
        float contentWidth = bar.right - contentLeft - 7f * u;
        float baseline = bar.centerY() + 7f * u;
        drawCompactMetric(c, contentLeft + contentWidth / 6f, baseline,
                vehicle.voltageMillivolts < 0 ? "—" : formatVoltage(vehicle.voltageMillivolts) + "V",
                1, u);
        drawCompactMetric(c, contentLeft + contentWidth / 2f, baseline,
                vehicle.fuelPercent < 0 ? "—" : vehicle.fuelPercent + "%", 3, u);
        drawCompactMetric(c, contentLeft + contentWidth * 5f / 6f, baseline,
                vehicle.coolantCelsius < 0 ? "—" : vehicle.coolantCelsius + "°C", 2, u);
    }

    private void drawCompactMetric(Canvas c, float centerX, float baseline, String value,
                                   int icon, float u) {
        float size = 20f * u;
        float textWidth = measureText(value, size, Typeface.BOLD);
        float iconSlot = 22f * u;
        float gap = 5f * u;
        float start = centerX - (iconSlot + gap + textWidth) / 2f;
        drawMetricIcon(c, icon, start + iconSlot / 2f, baseline - 6f * u, u);
        text(c, value, start + iconSlot + gap, baseline, size,
                textColor, Paint.Align.LEFT, Typeface.BOLD);
    }

    private void drawTurnIcon(Canvas c, int icon, RectF box, float u) {
        boolean blink = shouldBlinkTurnIcon();
        int alpha = blink ? pulseAlpha(255, 77, 500L) : 255;
        if (blink) requestAnimationFrame();
        Bitmap bitmap = turnBitmap(icon);
        if (bitmap == null) {
            stroke.setColor(Color.argb(alpha, 255, 255, 255));
            stroke.setStrokeWidth(crispStroke(5f * u));
            Path arrow = new Path();
            arrow.moveTo(box.centerX(), box.bottom - 17f * u);
            arrow.lineTo(box.centerX(), box.top + 25f * u);
            arrow.lineTo(box.centerX() - 14f * u, box.top + 39f * u);
            arrow.moveTo(box.centerX(), box.top + 25f * u);
            arrow.lineTo(box.centerX() + 14f * u, box.top + 39f * u);
            c.drawPath(arrow, stroke);
            return;
        }
        RectF target = new RectF(box.left + 4f * u, box.top + 4f * u,
                box.right - 4f * u, box.bottom - 4f * u);
        paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        paint.setAlpha(alpha);
        drawBitmapCenterInside(c, bitmap, target, paint);
        paint.setColorFilter(null);
        paint.setAlpha(255);
    }

    private void drawLaneStrip(Canvas c, RectF area, int[] icons, boolean[] advised, float u) {
        int count = Math.min(icons.length, 9);
        if (count <= 0) return;
        boolean fillWidth = count > 3;
        float dividerWidth = 1f * u;
        float dividerTotal = Math.max(0, count - 1) * dividerWidth;
        float slot = fillWidth
                ? (area.width() - dividerTotal) / count
                : Math.min(50f * u, (area.width() - dividerTotal) / count);
        float height = Math.min(area.height(), 50f * u);
        float contentWidth = slot * count + dividerTotal;
        float width = fillWidth ? area.width() : Math.min(area.width(), contentWidth);
        RectF box = new RectF(area.centerX() - width / 2f, area.centerY() - height / 2f,
                area.centerX() + width / 2f, area.centerY() + height / 2f);
        // Navi-Link normal LaneLineView: #1A66FF, 8dp corners, 50dp icons,
        // 1x34dp dividers; <=3 lanes wrap, >3 lanes distribute full width.
        paint.setColor(Color.rgb(26, 102, 255));
        c.drawRoundRect(box, 8f * u, 8f * u, paint);

        float cursor = box.left;
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                stroke.setColor(Color.argb(68, 255, 255, 255));
                stroke.setStrokeWidth(crispStroke(1f * u));
                float dividerX = cursor + dividerWidth / 2f;
                c.drawLine(dividerX, box.centerY() - 17f * u,
                        dividerX, box.centerY() + 17f * u, stroke);
                cursor += dividerWidth;
            }
            float center = cursor + slot / 2f;
            Bitmap bitmap = laneBitmap(icons[i]);
            if (bitmap != null) {
                RectF target = new RectF(center - (slot - 2f * u) / 2f,
                        box.top + 4f * u, center + (slot - 2f * u) / 2f,
                        box.bottom - 4f * u);
                boolean advisedLane = i < advised.length && advised[i];
                int advisedAlpha = pulseAlpha(255, 77, 500L);
                if (advisedLane) requestAnimationFrame();
                paint.setAlpha(advisedLane ? advisedAlpha : 255);
                paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE,
                        PorterDuff.Mode.SRC_IN));
                drawBitmapCenterInside(c, bitmap, target, paint);
                paint.setColorFilter(null);
                paint.setAlpha(255);
            }
            cursor += slot;
        }
    }

    private static void drawBitmapCenterInside(Canvas c, Bitmap bitmap, RectF bounds,
                                               Paint bitmapPaint) {
        if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0
                || bounds.width() <= 0f || bounds.height() <= 0f) return;
        float scale = Math.min(bounds.width() / bitmap.getWidth(),
                bounds.height() / bitmap.getHeight());
        float width = bitmap.getWidth() * scale;
        float height = bitmap.getHeight() * scale;
        RectF target = new RectF(bounds.centerX() - width / 2f,
                bounds.centerY() - height / 2f,
                bounds.centerX() + width / 2f,
                bounds.centerY() + height / 2f);
        c.drawBitmap(bitmap, null, target, bitmapPaint);
    }

    private void drawRemainingLights(Canvas c, float right, float cy, int count, float u) {
        String value = count + "个";
        float textSize = 20f * u;
        float textWidth = measureText(value, textSize, Typeface.BOLD);
        float groupWidth = 40f * u + 4f * u + textWidth;
        float left = right - groupWidth;
        Bitmap bitmap = cameraBitmap(2);
        RectF iconBounds = new RectF(left, cy - 20f * u,
                left + 40f * u, cy + 20f * u);
        if (bitmap != null) {
            // Navi-Link uses camera_light and rotates the ImageView by 90 degrees.
            int save = c.save();
            c.rotate(90f, iconBounds.centerX(), iconBounds.centerY());
            drawBitmapCenterInside(c, bitmap, iconBounds, paint);
            c.restoreToCount(save);
        }
        text(c, value, left + 44f * u, cy + 7f * u, textSize,
                textColor, Paint.Align.LEFT, Typeface.BOLD);
    }

    private void drawTrafficLightCapsule(Canvas c, RectF box, int status, int direction,
                                         int countdown, boolean navi, boolean compact,
                                         float u) {
        paint.setColor(nightMode ? Color.rgb(0, 42, 80) : Color.rgb(225, 232, 239));
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, paint);
        stroke.setStrokeWidth(crispStroke(2f * u));
        stroke.setColor(Color.argb(52, 255, 255, 255));
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, stroke);
        float iconSize = (compact ? 35f : 48f) * u;
        iconSize = Math.min(iconSize, box.height() - 2f * u);
        float iconCx = box.left + 2f * u + iconSize / 2f;
        int active = trafficColor(status, navi);
        RectF iconBounds = new RectF(iconCx - iconSize / 2f,
                box.centerY() - iconSize / 2f,
                iconCx + iconSize / 2f, box.centerY() + iconSize / 2f);
        Bitmap light = trafficLightBitmap(status, navi);
        if (light != null) drawBitmapCenterInside(c, light, iconBounds, paint);
        Bitmap arrow = trafficDirectionBitmap(direction, navi);
        if (arrow != null) {
            float inset = Math.min(8f * u, iconSize * 0.23f);
            RectF arrowBounds = new RectF(iconBounds.left + inset,
                    iconBounds.top + inset, iconBounds.right - inset,
                    iconBounds.bottom - inset);
            drawBitmapCenterInside(c, arrow, arrowBounds, paint);
        }
        float countSize = (compact ? 25f : 35f) * u;
        text(c, String.valueOf(countdown), box.right - (compact ? 5f : 8f) * u,
                box.centerY() + countSize * 0.34f, countSize,
                active, Paint.Align.RIGHT, Typeface.BOLD);
    }

    private void drawCameraCapsule(Canvas c, RectF box, float u) {
        paint.setColor(nightMode ? Color.rgb(0, 42, 80) : Color.rgb(225, 232, 239));
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, paint);
        stroke.setStrokeWidth(crispStroke(2f * u));
        stroke.setColor(Color.argb(52, 255, 255, 255));
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, stroke);

        float iconSize = Math.min(40f * u, box.height() - 4f * u);
        float iconCx = box.left + 4f * u + iconSize / 2f;
        float iconCy = box.centerY();
        if (navigation.cameraSpeed > 0) {
            paint.setColor(Color.WHITE);
            c.drawCircle(iconCx, iconCy, iconSize / 2f, paint);
            stroke.setStrokeWidth(crispStroke(2.4f * u));
            stroke.setColor(redBrightColor);
            c.drawCircle(iconCx, iconCy, iconSize / 2f - 1.2f * u, stroke);
            text(c, String.valueOf(navigation.cameraSpeed), iconCx,
                    iconCy + 6f * u, 18f * u, Color.rgb(20, 21, 24),
                    Paint.Align.CENTER, Typeface.BOLD);
        } else {
            drawCameraTypeIcon(c, iconCx, iconCy, iconSize, u);
        }
        // Navi-Link shows the raw metre value without appending a unit in this
        // compact capsule (for example, the photographed by-foot camera: 364).
        String distance = String.valueOf(Math.max(0, navigation.cameraDistance));
        float textX = box.left + 8f * u + iconSize;
        text(c, ellipsize(distance, box.right - textX - 7f * u,
                        25f * u, Typeface.NORMAL),
                textX, iconCy + 8f * u, 25f * u, textColor,
                Paint.Align.LEFT, Typeface.NORMAL);
    }

    private float cameraCapsuleWidth(float u) {
        float textSize = 25f * u;
        String distance = String.valueOf(Math.max(0, navigation.cameraDistance));
        // Navi-Link layout: 4 start padding + 40 icon + 4 gap + text + 10 end padding.
        return Math.max(115f * u, 58f * u
                + measureText(distance, textSize, Typeface.NORMAL));
    }

    private void drawCameraTypeIcon(Canvas c, float cx, float cy, float size, float u) {
        paint.setColor(Color.WHITE);
        c.drawCircle(cx, cy, size / 2f, paint);
        stroke.setStrokeWidth(crispStroke(2.4f * u));
        stroke.setColor(Color.rgb(240, 0, 0));
        c.drawCircle(cx, cy, size / 2f - 1.2f * u, stroke);

        Bitmap bitmap = cameraBitmap(navigation.cameraType);
        if (bitmap == null) return;
        RectF target = new RectF(cx - size / 2f + 3f * u, cy - size / 2f + 3f * u,
                cx + size / 2f - 3f * u, cy + size / 2f - 3f * u);
        paint.setColorFilter(null);
        paint.setAlpha(255);
        drawBitmapCenterInside(c, bitmap, target, paint);
    }

    private boolean hasActiveCruiseLights() {
        for (int value : navigation.cruiseLightCountdowns) {
            if (value > 0) return true;
        }
        return false;
    }

    private void drawCruiseTrafficLights(Canvas c, RectF card, float top, float scale) {
        int count = 0;
        int limit = Math.min(navigation.cruiseLightCountdowns.length, 6);
        for (int i = 0; i < limit; i++) {
            if (navigation.cruiseLightCountdowns[i] > 0) count++;
        }
        if (count == 0) return;
        boolean compact = count > 3;
        float gap = 4f * scale;
        float available = card.width() - 20f * scale;
        float desiredWidth = (compact ? 70f : 96f) * scale;
        float width = Math.min(desiredWidth,
                (available - Math.max(0, count - 1) * gap) / Math.max(1, count));
        float total = count * width + Math.max(0, count - 1) * gap;
        float left = card.centerX() - total / 2f;
        float componentScale = Math.min(scale,
                Math.max(.62f * scale, width / (compact ? 70f : 96f)));
        int visibleIndex = 0;
        for (int i = 0; i < limit; i++) {
            if (navigation.cruiseLightCountdowns[i] <= 0) continue;
            RectF capsule = new RectF(left + visibleIndex * (width + gap), top,
                    left + visibleIndex * (width + gap) + width,
                    top + (compact ? 40f : 50f) * scale);
            int status = i < navigation.cruiseLightStatuses.length
                    ? navigation.cruiseLightStatuses[i] : -1;
            int direction = i < navigation.cruiseLightDirections.length
                    ? navigation.cruiseLightDirections[i] : 2;
            drawTrafficLightCapsule(c, capsule, status, direction,
                    navigation.cruiseLightCountdowns[i], false, compact, componentScale);
            visibleIndex++;
        }
    }

    private void drawRouteProgress(Canvas c, RectF bar, float u) {
        RectF colorBar = new RectF(bar.left, bar.centerY() - 2f * u,
                bar.right, bar.centerY() + 2f * u);
        Path clip = new Path();
        clip.addRoundRect(colorBar, colorBar.height() / 2f, colorBar.height() / 2f,
                Path.Direction.CW);
        int save = c.save();
        c.clipPath(clip);
        paint.setColor(nightMode ? Color.rgb(50, 51, 57) : Color.rgb(200, 204, 209));
        c.drawRect(colorBar, paint);
        if (navigation.tmcTotalDistance > 0 && navigation.tmcStatuses.length > 0) {
            float x = colorBar.left;
            int count = Math.min(navigation.tmcStatuses.length, navigation.tmcDistances.length);
            for (int i = 0; i < count; i++) {
                float width = colorBar.width() * navigation.tmcDistances[i]
                        / Math.max(1f, navigation.tmcTotalDistance);
                float right = i == count - 1 ? colorBar.right
                        : Math.min(colorBar.right, x + width);
                paint.setColor(tmcColor(navigation.tmcStatuses[i]));
                c.drawRect(x, colorBar.top, right, colorBar.bottom, paint);
                x = right;
            }
        } else {
            float marker = colorBar.left + colorBar.width()
                    * clamp01(navigation.routeProgress / 100f);
            paint.setColor(nightMode ? Color.rgb(100, 102, 109) : Color.rgb(126, 132, 139));
            c.drawRect(colorBar.left, colorBar.top, marker, colorBar.bottom, paint);
            paint.setColor(Color.rgb(28, 190, 90));
            c.drawRect(marker, colorBar.top, colorBar.right, colorBar.bottom, paint);
        }
        c.restoreToCount(save);
        float progress = navigation.tmcTotalDistance > 0
                ? navigation.tmcFinishDistance / (float) navigation.tmcTotalDistance
                : navigation.routeProgress / 100f;
        float markerSize = 10f * u;
        float markerX = colorBar.left + colorBar.width() * clamp01(progress);
        markerX = Math.max(colorBar.left + markerSize / 2f,
                Math.min(markerX, colorBar.right - markerSize / 2f));
        Bitmap marker = navigationMarkerBitmap();
        if (marker != null) {
            RectF markerBounds = new RectF(markerX - markerSize / 2f,
                    colorBar.centerY() - markerSize / 2f,
                    markerX + markerSize / 2f,
                    colorBar.centerY() + markerSize / 2f);
            drawBitmapCenterInside(c, marker, markerBounds, paint);
        }
    }

    private void drawBigDipper(Canvas c, float cx, float cy, float u) {
        final float[] x = {-108f, -73f, -37f, -4f, 34f, 70f, 26f};
        final float[] y = {18f, -7f, 1f, 17f, -21f, 13f, 48f};
        final int[] path = {0, 1, 2, 3, 4, 5, 6, 3};

        stroke.setStrokeWidth(crispStroke(2.2f * u));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(nightMode
                ? Color.argb(180, 112, 114, 124)
                : Color.argb(170, 105, 112, 120));
        for (int i = 1; i < path.length; i++) {
            int from = path[i - 1];
            int to = path[i];
            c.drawLine(cx + x[from] * u, cy + y[from] * u,
                    cx + x[to] * u, cy + y[to] * u, stroke);
        }

        for (int i = 0; i < x.length; i++) {
            float starX = cx + x[i] * u;
            float starY = cy + y[i] * u;
            float core = (i == 0 || i == 3) ? 5f * u : 4.2f * u;
            paint.setColor(Color.argb(nightMode ? 45 : 34,
                    Color.red(redBrightColor), Color.green(redBrightColor),
                    Color.blue(redBrightColor)));
            c.drawCircle(starX, starY, 8f * u, paint);
            paint.setColor(redBrightColor);
            c.drawCircle(starX, starY, core, paint);
            paint.setColor(Color.argb(185, 255, 255, 255));
            c.drawCircle(starX - 1.1f * u, starY - 1.1f * u, 1.15f * u, paint);
        }
    }

    private boolean isOverspeedWarningActive() {
        if (!overspeedWarningEnabled) return false;
        int limit;
        if (navigation.mode == NavigationSnapshot.MODE_NAVI) {
            limit = navigation.limitedSpeed;
        } else if (navigation.mode == NavigationSnapshot.MODE_CRUISE) {
            limit = navigation.cameraSpeed;
        } else {
            return false;
        }
        if (limit <= 0) return false;
        int trigger = Math.round(limit * (1f + overspeedThreshold / 100f));
        return navigation.currentSpeed > trigger;
    }

    private void drawOverspeedBorder(Canvas c, RectF card, float u) {
        RectF border = new RectF(card);
        border.inset(4f * u, 4f * u);
        int alpha = pulseAlpha(255, 51, 500L);
        stroke.setColor(Color.argb(alpha, 255, 32, 54));
        stroke.setStrokeWidth(crispStroke(3f * u));
        c.drawRoundRect(border, 13f * u, 13f * u, stroke);
        requestAnimationFrame();
    }

    /** Mirrors Navi-Link: blink only the turn glyph when the manoeuvre is under 500 m. */
    private boolean shouldBlinkTurnIcon() {
        if (navigation.mode != NavigationSnapshot.MODE_NAVI) return false;
        String distance = navigation.segmentDistance == null
                ? "" : navigation.segmentDistance.trim();
        if (distance.isEmpty()) return false;
        if ("现在".equals(distance)) return true;
        try {
            String clean = distance.replaceAll("[^0-9.]", "");
            if (clean.isEmpty()) return false;
            float value = Float.parseFloat(clean);
            String lower = distance.toLowerCase(Locale.ROOT);
            if (distance.contains("公里") || lower.contains("km")) value *= 1000f;
            return value < 500f;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static int pulseAlpha(int high, int low, long halfCycleMs) {
        long fullCycle = halfCycleMs * 2L;
        long phase = SystemClock.uptimeMillis() % fullCycle;
        float progress = phase <= halfCycleMs
                ? phase / (float) halfCycleMs
                : (fullCycle - phase) / (float) halfCycleMs;
        return Math.round(high + (low - high) * progress);
    }

    private void requestAnimationFrame() {
        if (!active || animationFrameScheduled) return;
        animationFrameScheduled = true;
        postDelayed(animationFrame, 50L);
    }

    private void drawRoadPulse(Canvas c, float cx, float cy, float u) {
        stroke.setStrokeWidth(crispStroke(3f * u));
        stroke.setColor(Color.argb(nightMode ? 140 : 105,
                Color.red(redBrightColor), Color.green(redBrightColor),
                Color.blue(redBrightColor)));
        Path road = new Path();
        road.moveTo(cx - 55f * u, cy + 36f * u);
        road.cubicTo(cx - 35f * u, cy + 9f * u, cx - 15f * u, cy + 9f * u,
                cx - 8f * u, cy - 12f * u);
        road.cubicTo(cx, cy - 37f * u, cx + 33f * u, cy - 25f * u,
                cx + 51f * u, cy - 47f * u);
        c.drawPath(road, stroke);
        paint.setColor(redBrightColor);
        c.drawCircle(cx - 55f * u, cy + 36f * u, 5f * u, paint);
        c.drawCircle(cx + 51f * u, cy - 47f * u, 5f * u, paint);
    }

    private Bitmap turnBitmap(int icon) {
        int normalized = icon >= 2 && icon <= 20 ? icon : 20;
        Bitmap cached = turnBitmaps.get(normalized);
        if (cached != null) return cached;
        int id = getResources().getIdentifier("nav_turn_" + normalized,
                "drawable", getContext().getPackageName());
        if (id == 0) return null;
        Bitmap decoded = BitmapFactory.decodeResource(getResources(), id);
        if (decoded != null) turnBitmaps.put(normalized, decoded);
        return decoded;
    }

    private Bitmap laneBitmap(int icon) {
        Bitmap cached = laneBitmaps.get(icon);
        if (cached != null) return cached;
        int id = getResources().getIdentifier("lane_pdf_" + icon,
                "drawable", getContext().getPackageName());
        if (id == 0) {
            id = getResources().getIdentifier("lane_special_unknown",
                    "drawable", getContext().getPackageName());
        }
        if (id == 0) return null;
        Bitmap decoded = BitmapFactory.decodeResource(getResources(), id);
        if (decoded != null) laneBitmaps.put(icon, decoded);
        return decoded;
    }

    private Bitmap cameraBitmap(int cameraType) {
        Bitmap cached = cameraBitmaps.get(cameraType);
        if (cached != null) return cached;
        int id = getResources().getIdentifier(cameraIconName(cameraType),
                "drawable", getContext().getPackageName());
        if (id == 0) return null;
        Bitmap decoded = BitmapFactory.decodeResource(getResources(), id);
        if (decoded != null) cameraBitmaps.put(cameraType, decoded);
        return decoded;
    }

    private Bitmap navigationMarkerBitmap() {
        if (navigationMarkerBitmap != null) return navigationMarkerBitmap;
        int id = getResources().getIdentifier("navigation_icon",
                "drawable", getContext().getPackageName());
        if (id != 0) navigationMarkerBitmap = BitmapFactory.decodeResource(getResources(), id);
        return navigationMarkerBitmap;
    }

    private Bitmap trafficLightBitmap(int status, boolean navi) {
        int state;
        if (navi) {
            state = status == 4 ? 3 : status == 1 ? 1 : 2;
        } else {
            state = status == 1 ? 3 : status == 0 ? 1 : 2;
        }
        Bitmap cached = trafficLightBitmaps.get(state);
        if (cached != null) return cached;
        String name = state == 3 ? "light_gree_01"
                : state == 1 ? "light_red_01" : "light_yellow_01";
        return loadTrafficLightBitmap(state, name);
    }

    private Bitmap trafficDirectionBitmap(int direction, boolean navi) {
        int normalized;
        if (navi) {
            normalized = direction >= 1 && direction <= 4 ? direction : 4;
        } else {
            normalized = direction == 1 ? 1 : direction == 3 ? 2 : 4;
        }
        int key = 10 + normalized;
        Bitmap cached = trafficLightBitmaps.get(key);
        if (cached != null) return cached;
        String name;
        switch (normalized) {
            case 1: name = "light_left"; break;
            case 2: name = "light_right"; break;
            case 3: name = "light_u_turn"; break;
            default: name = "light_straight"; break;
        }
        return loadTrafficLightBitmap(key, name);
    }

    private Bitmap loadTrafficLightBitmap(int key, String name) {
        int id = getResources().getIdentifier(name,
                "drawable", getContext().getPackageName());
        if (id == 0) return null;
        Bitmap decoded = BitmapFactory.decodeResource(getResources(), id);
        if (decoded != null) trafficLightBitmaps.put(key, decoded);
        return decoded;
    }

    private static String cameraIconName(int cameraType) {
        switch (cameraType) {
            case 6:
            case 20: return "camera_bicycle";
            case 4:
            case 16: return "camera_bus";
            case 13:
            case 1015: return "camera_byfoot";
            case 11:
            case 1099: return "camera_etc";
            case 29:
            case 1029: return "camera_hov";
            case 22:
            case 1001: return "camera_lamp";
            case 2:
            case 15: return "camera_light";
            case 21:
            case 1017: return "camera_park";
            case 19:
            case 1005: return "camera_phone";
            case 12:
            case 1030: return "camera_press";
            case 26:
            case 1024: return "camera_railway";
            case 30:
            case 1012: return "camera_recycle";
            case 25:
            case 1016: return "camera_reverse";
            case 18:
            case 1002: return "camera_safe";
            case 24:
            case 1021: return "camera_sonar";
            case 28:
            case 1028: return "camera_space";
            case 5: return "camera_urgen";
            case 27:
            case 1011: return "camera_tail";
            default: return "camera_default";
        }
    }

    private int trafficColor(int status, boolean navi) {
        if (navi) {
            if (status == 4) return Color.rgb(52, 199, 89);
            if (status == 1) return Color.rgb(255, 51, 51);
        } else {
            if (status == 1) return Color.rgb(52, 199, 89);
            if (status == 0) return Color.rgb(255, 51, 51);
        }
        return Color.rgb(204, 153, 0);
    }

    private static int tmcColor(int status) {
        switch (status) {
            case 0: return Color.rgb(33, 150, 243);
            case 10: return Color.rgb(102, 102, 102);
            case 1: return Color.rgb(26, 191, 84);
            case 2: return Color.rgb(255, 214, 0);
            case 3: return Color.rgb(255, 23, 68);
            case 4: return Color.rgb(183, 28, 28);
            case 5: return Color.rgb(0, 125, 93);
            default: return Color.rgb(58, 61, 67);
        }
    }

    private float measureText(String value, float size, int style) {
        paint.setTextSize(crispTextSize(size));
        paint.setTypeface(Typeface.create("sans-serif", style));
        return paint.measureText(value == null ? "" : value);
    }

    private String ellipsize(String value, float maxWidth, float size, int style) {
        String source = value == null ? "" : value.trim();
        if (source.isEmpty() || measureText(source, size, style) <= maxWidth) return source;
        String suffix = "…";
        int end = source.length();
        while (end > 0 && measureText(source.substring(0, end) + suffix, size, style) > maxWidth) {
            end--;
        }
        return end <= 0 ? suffix : source.substring(0, end) + suffix;
    }

    private static String distanceNumber(String value) {
        String text = value == null ? "" : value.trim();
        if (text.endsWith("公里")) return text.substring(0, text.length() - 2);
        if (text.endsWith("米")) return text.substring(0, text.length() - 1);
        return text.isEmpty() ? "—" : text;
    }

    private static String distanceUnit(String value) {
        String text = value == null ? "" : value.trim();
        if (text.endsWith("公里")) return "公里";
        if (text.endsWith("米")) return "米";
        return "";
    }

    private static String joinSummary(String distance, String time) {
        String left = distance == null ? "" : distance.trim();
        String right = time == null ? "" : time.trim();
        if (left.isEmpty()) return right;
        if (right.isEmpty()) return left;
        return left + " · " + right;
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) return value.trim();
        }
        return "";
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private void drawSecondTicks(Canvas c, RectF r, int second, float u) {
        float inset = 12f * u;
        RectF line = new RectF(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset);
        float perimeter = 2f * (line.width() + line.height());
        float start = line.width() / 2f;
        for (int i = 0; i < 60; i++) {
            float d = (start + perimeter * i / 60f) % perimeter;
            float x;
            float y;
            if (d <= line.width()) {
                x = line.left + d;
                y = line.top;
            } else if (d <= line.width() + line.height()) {
                x = line.right;
                y = line.top + d - line.width();
            } else if (d <= line.width() * 2f + line.height()) {
                x = line.right - (d - line.width() - line.height());
                y = line.bottom;
            } else {
                x = line.left;
                y = line.bottom - (d - line.width() * 2f - line.height());
            }
            paint.setColor(i <= second ? redBrightColor
                    : nightMode ? Color.rgb(65, 65, 72) : Color.rgb(190, 195, 201));
            float size = (i % 5 == 0 ? 3.2f : 2.2f) * u;
            c.drawCircle(x, y, size, paint);
        }
    }

    private void drawGearValue(Canvas c, float cx, float cy, float u) {
        paint.setColor(Color.argb(nightMode ? 38 : 28,
                Color.red(redBrightColor), Color.green(redBrightColor),
                Color.blue(redBrightColor)));
        c.drawCircle(cx, cy, 44f * u, paint);
        centeredText(c, vehicle.gearText(), cx, cy, 38f * u, textColor, Typeface.BOLD);
    }

    private void drawInstrumentMetric(Canvas c, float centerX, float baseline, String value,
                                      int icon, float u) {
        float textSize = crispTextSize(27f * u);
        paint.setTextSize(textSize);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        float textWidth = paint.measureText(value);
        float iconSlot = 29f * u;
        float gap = 8f * u;
        float groupWidth = iconSlot + gap + textWidth;
        float groupLeft = centerX - groupWidth / 2f;
        drawMetricIcon(c, icon, groupLeft + iconSlot / 2f,
                baseline - 8f * u, u * 1.35f);
        text(c, value, groupLeft + iconSlot + gap, baseline + 1f * u,
                27f * u, textColor, Paint.Align.LEFT, Typeface.BOLD);
    }

    private void drawWarnings(Canvas c, RectF r, float u) {
        String warning = "";
        if (vehicle.doorMask > 0) warning = "车门未关";
        if (vehicle.handBrake == 1) warning = appendWarning(warning, "手刹");
        if (vehicle.seatBelt == 0) warning = appendWarning(warning, "安全带");
        if (warning.isEmpty()) return;
        text(c, warning, r.right - 28f * u, r.top + 36f * u, 12f * u,
                redBrightColor, Paint.Align.RIGHT, Typeface.BOLD);
    }

    private void drawVerticalGauge(Canvas c, RectF area, int raw, int max,
                                   boolean rightSide, float u) {
        float panelWidth = Math.min(area.width(), 106f * u);
        float cx = area.centerX();
        RectF panel = new RectF(cx - panelWidth / 2f, area.top - 7f * u,
                cx + panelWidth / 2f, area.bottom + 7f * u);
        drawGaugePanel(c, panel, u);

        String value;
        if (raw < 0) {
            value = "—";
        } else if (rightSide) {
            value = String.format(Locale.US, "%.1f", raw / 1000f);
        } else {
            value = String.valueOf(raw);
        }
        gaugeValueText(c, value, cx, panel.top + 58f * u, 49f * u, textColor);
        text(c, rightSide ? "×1000 RPM" : "KM/H", cx, panel.top + 79f * u,
                14f * u, redBrightColor, Paint.Align.CENTER, Typeface.BOLD);

        float meterTop = panel.top + 108f * u;
        float meterBottom = panel.bottom - 12f * u;
        float ratio = raw < 0 ? 0f : Math.max(0f, Math.min(1f, raw / (float) max));
        drawSlimSegmentedMeter(c, panel, meterTop, meterBottom, ratio, rightSide, u);
    }

    private void drawGaugePanel(Canvas c, RectF panel, float u) {
        paint.setShader(new LinearGradient(panel.left, panel.top, panel.right, panel.bottom,
                nightMode
                        ? new int[]{Color.rgb(25, 26, 31), Color.rgb(12, 13, 17)}
                        : new int[]{Color.rgb(255, 255, 255), Color.rgb(237, 239, 242)},
                null, Shader.TileMode.CLAMP));
        c.drawRoundRect(panel, 17f * u, 17f * u, paint);
        paint.setShader(null);
        stroke.setStrokeWidth(crispStroke(1.1f * u));
        stroke.setColor(nightMode ? Color.rgb(43, 45, 52) : Color.rgb(214, 218, 223));
        c.drawRoundRect(panel, 17f * u, 17f * u, stroke);

        paint.setColor(Color.argb(nightMode ? 22 : 15,
                Color.red(redBrightColor), Color.green(redBrightColor),
                Color.blue(redBrightColor)));
        RectF glow = new RectF(panel.left + 4f * u, panel.top + 4f * u,
                panel.right - 4f * u, panel.bottom - 4f * u);
        c.drawRoundRect(glow, 14f * u, 14f * u, paint);
    }

    private void drawSlimSegmentedMeter(Canvas c, RectF panel, float top, float bottom,
                                         float ratio, boolean rightSide, float u) {
        final int count = 12;
        float gap = 6f * u;
        float segmentHeight = (bottom - top - gap * (count - 1)) / count;
        float left = panel.left + 17f * u;
        float right = panel.right - 17f * u;
        int active = Math.round(ratio * count);
        for (int i = 0; i < count; i++) {
            float segmentBottom = bottom - i * (segmentHeight + gap);
            float segmentTop = segmentBottom - segmentHeight;
            int save = c.save();
            // The reference cluster uses clearly mirrored slashes, not almost
            // horizontal pills. Four degrees stays legible after Jovi rescales
            // the 800 x 480 surface while retaining rounded ends.
            c.rotate(rightSide ? 4.2f : -4.2f,
                    (left + right) / 2f, (segmentTop + segmentBottom) / 2f);
            if (i < active) {
                paint.setShader(new LinearGradient(left, 0f, right, 0f,
                        rightSide ? new int[]{redColor, redBrightColor}
                                : new int[]{redBrightColor, redColor},
                        null, Shader.TileMode.CLAMP));
            } else {
                paint.setShader(null);
                paint.setColor(nightMode ? Color.rgb(38, 39, 45) : Color.rgb(213, 216, 220));
            }
            RectF segment = new RectF(Math.round(left), Math.round(segmentTop),
                    Math.round(right), Math.round(segmentBottom));
            float radius = Math.max(2f, Math.round(3.2f * u));
            c.drawRoundRect(segment, radius, radius, paint);
            c.restoreToCount(save);
        }
        paint.setShader(null);
    }

    private void drawFuelIcon(Canvas c, float cx, float cy, float u) {
        stroke.setColor(redBrightColor);
        stroke.setStrokeWidth(crispStroke(1.9f * u));
        RectF body = new RectF(cx - 7f * u, cy - 9f * u, cx + 5f * u, cy + 9f * u);
        c.drawRoundRect(body, 2f * u, 2f * u, stroke);
        c.drawRect(cx - 4f * u, cy - 6f * u, cx + 2f * u, cy - 2f * u, stroke);
        Path hose = new Path();
        hose.moveTo(cx + 5f * u, cy - 5f * u);
        hose.lineTo(cx + 9f * u, cy - 1f * u);
        hose.lineTo(cx + 9f * u, cy + 5f * u);
        c.drawPath(hose, stroke);
    }

    private void drawMetricIcon(Canvas c, int icon, float cx, float cy, float u) {
        stroke.setColor(redBrightColor);
        stroke.setStrokeWidth(crispStroke(1.9f * u));
        if (icon == 1) {
            RectF battery = new RectF(cx - 10f * u, cy - 7f * u, cx + 10f * u, cy + 7f * u);
            c.drawRoundRect(battery, 2f * u, 2f * u, stroke);
            c.drawLine(cx - 7f * u, cy - 9f * u, cx - 3f * u, cy - 9f * u, stroke);
            c.drawLine(cx + 3f * u, cy - 9f * u, cx + 7f * u, cy - 9f * u, stroke);
            c.drawLine(cx - 6f * u, cy, cx - 1f * u, cy, stroke);
            c.drawLine(cx - 3.5f * u, cy - 2.5f * u, cx - 3.5f * u, cy + 2.5f * u, stroke);
            c.drawLine(cx + 2f * u, cy, cx + 7f * u, cy, stroke);
        } else if (icon == 2) {
            float tx = cx - 5f * u;
            c.drawCircle(tx, cy + 4f * u, 4f * u, stroke);
            c.drawLine(tx, cy + 1f * u, tx, cy - 8f * u, stroke);
            c.drawRoundRect(new RectF(tx - 2.5f * u, cy - 10f * u, tx + 2.5f * u, cy + 4f * u),
                    2.5f * u, 2.5f * u, stroke);
            Path upperWave = new Path();
            upperWave.moveTo(cx + 1f * u, cy + 1f * u);
            upperWave.quadTo(cx + 4f * u, cy - 1f * u, cx + 7f * u, cy + 1f * u);
            upperWave.quadTo(cx + 10f * u, cy + 3f * u, cx + 13f * u, cy + 1f * u);
            c.drawPath(upperWave, stroke);
            Path lowerWave = new Path();
            lowerWave.moveTo(cx + 1f * u, cy + 6f * u);
            lowerWave.quadTo(cx + 4f * u, cy + 4f * u, cx + 7f * u, cy + 6f * u);
            lowerWave.quadTo(cx + 10f * u, cy + 8f * u, cx + 13f * u, cy + 6f * u);
            c.drawPath(lowerWave, stroke);
        } else {
            drawFuelIcon(c, cx, cy, u);
        }
    }

    private void drawGear(Canvas c, float cx, float cy, float r) {
        stroke.setColor(textColor);
        stroke.setStrokeWidth(2f);
        c.drawCircle(cx, cy, r * 0.52f, stroke);
        c.drawCircle(cx, cy, r * 0.18f, stroke);
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45);
            c.drawLine(cx + (float) Math.cos(a) * r * 0.68f, cy + (float) Math.sin(a) * r * 0.68f,
                    cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, stroke);
        }
    }

    private void drawRadar(Canvas c, float cx, float cy, float r) {
        stroke.setColor(textColor);
        stroke.setStrokeWidth(crispStroke(1.7f));
        c.drawCircle(cx, cy, r, stroke);
        c.drawCircle(cx, cy, r * 0.52f, stroke);
        c.drawLine(cx, cy, cx + r * 0.70f, cy - r * 0.70f, stroke);
        paint.setColor(redBrightColor);
        c.drawCircle(cx + r * 0.35f, cy - r * 0.35f, 2.5f, paint);
    }

    private void drawRoundPanel(Canvas c, RectF rect, int color, float radius) {
        paint.setShader(null);
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(rect, radius, radius, paint);
        stroke.setColor(nightMode
                ? Color.argb(110, 72, 72, 78)
                : Color.argb(52, 70, 76, 84));
        stroke.setStrokeWidth(1f);
        c.drawRoundRect(rect, radius, radius, stroke);
    }

    private void text(Canvas c, String value, float x, float baseline, float size, int color,
                      Paint.Align align, int style) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(crispTextSize(size));
        paint.setTextAlign(align);
        paint.setTypeface(Typeface.create("sans-serif", style));
        c.drawText(value, Math.round(x), Math.round(baseline), paint);
    }

    private void gaugeValueText(Canvas c, String value, float x, float baseline,
                                float size, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(crispTextSize(size));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        c.drawText(value, Math.round(x), Math.round(baseline), paint);
    }

    private void centeredText(Canvas c, String value, float cx, float cy, float size,
                              int color, int style) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(crispTextSize(size));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif", style));
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float baseline = cy - (metrics.ascent + metrics.descent) / 2f;
        c.drawText(value, Math.round(cx), Math.round(baseline), paint);
    }

    private static float crispTextSize(float value) {
        return Math.max(MIN_PROJECTED_TEXT_PX, Math.round(value));
    }

    private static float crispStroke(float value) {
        return Math.max(1f, Math.round(value));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (embedded) return false;
        if (event.getAction() != MotionEvent.ACTION_UP) return true;
        float x = drawScale <= 0f ? event.getX()
                : (event.getX() - drawOffsetX) / drawScale;
        float y = drawScale <= 0f ? event.getY()
                : (event.getY() - drawOffsetY) / drawScale;
        if (settingsHit.contains(x, y)) {
            if (actions != null) actions.onOpenSettings();
            performClick();
        } else if (scanHit.contains(x, y)) {
            if (actions != null) actions.onScanNow();
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private static String appendWarning(String current, String next) {
        return current.isEmpty() ? next : current + " · " + next;
    }

    private static String formatVoltage(int millivolts) {
        return String.format(Locale.CHINA, "%.1f", millivolts / 1000f);
    }

}
