package com.limelight.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.view.DisplayCutout;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import com.limelight.nvstream.input.ControllerPacket;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Eclipse modern translucent glass virtual gamepad controller.
 * Obsidian dark glass + Cyan/Amber accents matching EclipseOverlayView & EclipseKeyboardView.
 *
 * Features:
 * - True multi-touch (up to 10 simultaneous pointers)
 * - Pass-through on empty screen areas so gameplay touch/mouse still works
 * - L2/L1, R2/R1 shoulder triggers, Left & Right analog sticks, 8-way D-Pad, A/B/X/Y (or PS symbols)
 * - Bottom-center pill bar: SELECT · Eclipse Ring (tap = menu, hold = Guide) · START · L3·R3 toggle
 * - L3 and R3 hidden by default; toggled via virtual keyboard, bar chip, Quick Menu or Settings
 * - Opacity, scale, button style (Xbox / PlayStation), haptic feedback & drag-to-reposition Edit Mode
 */
public class EclipseVirtualControllerView extends View {
    public interface Listener {
        void onInputStateChanged(int buttonFlags, short lsX, short lsY, short rsX, short rsY, byte lt, byte rt);
        void onOpenMenu();
        void onShowL3R3Changed(boolean shown);
    }

    public static final int[] OPACITY_PRESETS = {30, 50, 70, 90};
    public static final int DEFAULT_OPACITY_PERCENT = 70;
    public static final int[] SCALE_PRESETS = {80, 90, 100, 115, 130};
    public static final int DEFAULT_SCALE_PERCENT = 100;
    public static final String STYLE_XBOX = "xbox";
    public static final String STYLE_PS = "ps";

    public static final String PREF_OPACITY = "eclipse_vpad_opacity";
    public static final String PREF_SCALE = "eclipse_vpad_scale";
    public static final String PREF_STYLE = "eclipse_vpad_style";
    public static final String PREF_SHOW_L3R3 = "eclipse_vpad_show_l3r3";
    public static final String PREF_LAYOUT = "eclipse_vpad_layout_v1";

    // Palette matching EclipseOverlayView & EclipseKeyboardView
    private static final int COL_GLASS_BG = 0xFF0B1220;
    private static final int COL_GLASS_CARD = 0xFF121B2E;
    private static final int COL_BORDER_SOFT = 0xFF64748B;
    private static final int COL_CYAN = 0xFF22D3EE;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_TEXT = 0xFFF1EFE8;
    private static final int COL_MUTED = 0xFF94A3B8;

    // Face button ring colors
    private static final int COL_XBOX_Y = 0xFFF59E0B; // Amber
    private static final int COL_XBOX_X = 0xFF38BDF8; // Sky Cyan
    private static final int COL_XBOX_B = 0xFFF87171; // Coral Red
    private static final int COL_XBOX_A = 0xFF34D399; // Emerald

    private static final int COL_PS_TRI = 0xFF34D399; // Emerald
    private static final int COL_PS_SQR = 0xFFF472B6; // Pink
    private static final int COL_PS_CIR = 0xFFF87171; // Coral
    private static final int COL_PS_CRS = 0xFF38BDF8; // Sky Cyan

    // Control group IDs (used for hit-testing, multi-touch tracking & drag-to-edit)
    private static final int ID_NONE = -1;
    private static final int ID_L2 = 0;
    private static final int ID_L1 = 1;
    private static final int ID_R2 = 2;
    private static final int ID_R1 = 3;
    private static final int ID_LSTICK = 4;
    private static final int ID_DPAD = 5;
    private static final int ID_FACE = 6;
    private static final int ID_RSTICK = 7;
    private static final int ID_CENTER_BAR = 8;
    private static final int ID_L3 = 9;
    private static final int ID_R3 = 10;
    private static final int GROUP_COUNT = 11;

    // Sub-actions inside CENTER_BAR
    private static final int BAR_NONE = 0;
    private static final int BAR_SELECT = 1;
    private static final int BAR_ECLIPSE = 2;
    private static final int BAR_START = 3;
    private static final int BAR_L3R3_TOGGLE = 4;

    private static final long GUIDE_LONG_PRESS_MS = 450L;
    private static final long GUIDE_PULSE_MS = 120L;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint editDashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tmpPath = new Path();
    private final RectF tmpRect = new RectF();

    // Normalized center positions [0..1] within safe area
    private final float[] normX = new float[GROUP_COUNT];
    private final float[] normY = new float[GROUP_COUNT];

    // Computed pixel bounds for each group
    private final RectF[] groupRects = new RectF[GROUP_COUNT];
    private final RectF selectRect = new RectF();
    private final RectF eclipseRect = new RectF();
    private final RectF startRect = new RectF();
    private final RectF l3r3ToggleRect = new RectF();

    // Edit-mode top toolbar bounds
    private final RectF editBannerRect = new RectF();
    private final RectF editSaveRect = new RectF();
    private final RectF editResetRect = new RectF();

    // Multi-touch pointer state
    private final Map<Integer, Integer> pointerToGroup = new HashMap<>();
    private final Map<Integer, Integer> pointerToBarSub = new HashMap<>();
    private int dragGroupId = ID_NONE;
    private float dragOffsetX = 0f;
    private float dragOffsetY = 0f;

    // Analog stick states (-1..1 in screen-right, screen-up convention)
    private int lStickPointerId = -1;
    private float lStickNormX = 0f, lStickNormY = 0f;
    private int rStickPointerId = -1;
    private float rStickNormX = 0f, rStickNormY = 0f;

    // Discrete states
    private boolean l2Down, l1Down, r2Down, r1Down;
    private boolean l3Down, r3Down;
    private boolean selectDown, startDown, eclipseDown;
    private int dpadFlags = 0;
    private int faceFlags = 0;
    private boolean guidePulseActive = false;

    // Last sent packet (avoid redundant traffic)
    private int lastButtonFlags = 0;
    private short lastLsX = 0, lastLsY = 0, lastRsX = 0, lastRsY = 0;
    private byte lastLt = 0, lastRt = 0;

    // Preferences & mode
    private int opacityPercent = DEFAULT_OPACITY_PERCENT;
    private int scalePercent = DEFAULT_SCALE_PERCENT;
    private String buttonStyle = STYLE_XBOX;
    private boolean flipFaceButtons = false;
    private boolean showL3R3 = false;
    private boolean vibrateEnabled = true;
    private boolean editMode = false;

    // Safe area insets (punch-hole cutout & navigation bar)
    private float safeLeft = 0f, safeTop = 0f, safeRight = 0f, safeBottom = 0f;
    private float density = 1f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Vibrator vibrator;
    private VibrationEffect hapticEffect;
    private Listener listener;

    private final Runnable guideLongPressRunnable = () -> {
        if (eclipseDown) {
            eclipseDown = false;
            guidePulseActive = true;
            triggerHaptic();
            emitInputState(true);
            handler.postDelayed(() -> {
                guidePulseActive = false;
                emitInputState(true);
            }, GUIDE_PULSE_MS);
            invalidate();
        }
    };

    public EclipseVirtualControllerView(Context context) {
        super(context);
        init(context);
    }

    public EclipseVirtualControllerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public EclipseVirtualControllerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            hapticEffect = VibrationEffect.createOneShot(12, 80);
        }

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);

        editDashPaint.setStyle(Paint.Style.STROKE);
        editDashPaint.setColor(COL_CYAN);
        editDashPaint.setStrokeWidth(dp(1.5f));
        editDashPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));

        for (int i = 0; i < GROUP_COUNT; i++) {
            groupRects[i] = new RectF();
        }

        setDefaultNormalizedPositions();
        loadPreferences();
        setFocusable(false);
        setClickable(false);
    }

    private void setDefaultNormalizedPositions() {
        // Left shoulder triggers
        normX[ID_L2] = 0.088f;
        normY[ID_L2] = 0.135f;
        normX[ID_L1] = 0.088f;
        normY[ID_L1] = 0.255f;

        // Right shoulder triggers
        normX[ID_R2] = 0.912f;
        normY[ID_R2] = 0.135f;
        normX[ID_R1] = 0.912f;
        normY[ID_R1] = 0.255f;

        // Left analog stick & D-pad
        normX[ID_LSTICK] = 0.115f;
        normY[ID_LSTICK] = 0.56f;
        normX[ID_DPAD] = 0.245f;
        normY[ID_DPAD] = 0.785f;

        // Face buttons & Right analog stick
        normX[ID_FACE] = 0.875f;
        normY[ID_FACE] = 0.56f;
        normX[ID_RSTICK] = 0.745f;
        normY[ID_RSTICK] = 0.785f;

        // Bottom-center pill bar (SELECT · Eclipse · START · L3·R3)
        normX[ID_CENTER_BAR] = 0.50f;
        normY[ID_CENTER_BAR] = 0.90f;

        // Hidden-by-default L3 & R3 buttons
        normX[ID_L3] = 0.085f;
        normY[ID_L3] = 0.86f;
        normX[ID_R3] = 0.915f;
        normY[ID_R3] = 0.86f;
    }

    public void loadPreferences() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getContext());
        opacityPercent = prefs.getInt(PREF_OPACITY, DEFAULT_OPACITY_PERCENT);
        scalePercent = prefs.getInt(PREF_SCALE, DEFAULT_SCALE_PERCENT);
        buttonStyle = prefs.getString(PREF_STYLE, STYLE_XBOX);
        showL3R3 = prefs.getBoolean(PREF_SHOW_L3R3, false);
        vibrateEnabled = prefs.getBoolean("checkbox_vibrate_osc", true);
        flipFaceButtons = prefs.getBoolean("checkbox_flip_face_buttons", false);

        String json = prefs.getString(PREF_LAYOUT, null);
        if (json != null && !json.isEmpty()) {
            try {
                JSONObject obj = new JSONObject(json);
                for (int i = 0; i < GROUP_COUNT; i++) {
                    String kx = "x_" + i;
                    String ky = "y_" + i;
                    if (obj.has(kx) && obj.has(ky)) {
                        normX[i] = clamp((float) obj.getDouble(kx), 0.04f, 0.96f);
                        normY[i] = clamp((float) obj.getDouble(ky), 0.06f, 0.94f);
                    }
                }
            } catch (Exception ignored) {
                setDefaultNormalizedPositions();
            }
        }
        computeLayout(getWidth(), getHeight());
        invalidate();
    }

    private void saveLayout() {
        try {
            JSONObject obj = new JSONObject();
            for (int i = 0; i < GROUP_COUNT; i++) {
                obj.put("x_" + i, normX[i]);
                obj.put("y_" + i, normY[i]);
            }
            PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                    .putString(PREF_LAYOUT, obj.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void resetLayout() {
        setDefaultNormalizedPositions();
        PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                .remove(PREF_LAYOUT).apply();
        computeLayout(getWidth(), getHeight());
        invalidate();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setOpacityPercent(int percent) {
        this.opacityPercent = clampInt(percent, 20, 100);
        invalidate();
    }

    public int getOpacityPercent() {
        return opacityPercent;
    }

    public void setScalePercent(int percent) {
        this.scalePercent = clampInt(percent, 70, 140);
        computeLayout(getWidth(), getHeight());
        invalidate();
    }

    public int getScalePercent() {
        return scalePercent;
    }

    public void setButtonStyle(String style) {
        this.buttonStyle = STYLE_PS.equals(style) ? STYLE_PS : STYLE_XBOX;
        invalidate();
    }

    public String getButtonStyle() {
        return buttonStyle;
    }

    public void setFlipFaceButtons(boolean flip) {
        this.flipFaceButtons = flip;
        invalidate();
    }

    public void setVibrateEnabled(boolean enabled) {
        this.vibrateEnabled = enabled;
    }

    public void setShowL3R3(boolean show) {
        if (this.showL3R3 != show) {
            this.showL3R3 = show;
            if (!show && (l3Down || r3Down)) {
                l3Down = false;
                r3Down = false;
                emitInputState(true);
            }
            computeLayout(getWidth(), getHeight());
            invalidate();
        }
    }

    public boolean isShowL3R3() {
        return showL3R3;
    }

    public void setEditMode(boolean enabled) {
        if (this.editMode != enabled) {
            if (enabled) {
                releaseAllInputs();
            } else {
                dragGroupId = ID_NONE;
                saveLayout();
            }
            this.editMode = enabled;
            invalidate();
        }
    }

    public boolean isEditMode() {
        return editMode;
    }

    public void releaseAllInputs() {
        handler.removeCallbacks(guideLongPressRunnable);
        pointerToGroup.clear();
        pointerToBarSub.clear();
        lStickPointerId = -1;
        rStickPointerId = -1;
        lStickNormX = lStickNormY = 0f;
        rStickNormX = rStickNormY = 0f;
        l2Down = l1Down = r2Down = r1Down = false;
        l3Down = r3Down = false;
        selectDown = startDown = eclipseDown = false;
        guidePulseActive = false;
        dpadFlags = 0;
        faceFlags = 0;
        emitInputState(true);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseAllInputs();
        super.onDetachedFromWindow();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        float pad = dp(8);
        safeLeft = pad;
        safeTop = dp(4);
        safeRight = pad;
        safeBottom = dp(4);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            DisplayCutout cutout = insets.getDisplayCutout();
            if (cutout != null) {
                safeLeft = Math.max(safeLeft, cutout.getSafeInsetLeft());
                safeTop = Math.max(safeTop, cutout.getSafeInsetTop());
                safeRight = Math.max(safeRight, cutout.getSafeInsetRight());
                safeBottom = Math.max(safeBottom, cutout.getSafeInsetBottom());
            }
        }
        computeLayout(getWidth(), getHeight());
        invalidate();
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (safeLeft == 0f) {
            safeLeft = dp(8);
            safeRight = dp(8);
            safeTop = dp(4);
            safeBottom = dp(4);
        }
        computeLayout(w, h);
    }

    private void computeLayout(int w, int h) {
        if (w <= 0 || h <= 0) return;

        float availW = Math.max(1f, w - safeLeft - safeRight);
        float availH = Math.max(1f, h - safeTop - safeBottom);
        float scale = (scalePercent / 100f) * clamp(Math.min(availH / 400f, availW / 860f), 0.72f, 1.32f);

        // Sizes in pixels
        float triggerW = dp(96) * scale;
        float triggerH = dp(38) * scale;
        float bumperW = dp(88) * scale;
        float bumperH = dp(30) * scale;
        float stickSize = dp(104) * scale;
        float dpadSize = dp(112) * scale;
        float faceSize = dp(126) * scale;
        float l3r3W = dp(58) * scale;
        float l3r3H = dp(32) * scale;

        float barH = dp(42) * scale;
        float barW = dp(286) * scale;

        setCenteredRect(groupRects[ID_L2], normX[ID_L2], normY[ID_L2], triggerW, triggerH, availW, availH);
        setCenteredRect(groupRects[ID_L1], normX[ID_L1], normY[ID_L1], bumperW, bumperH, availW, availH);
        setCenteredRect(groupRects[ID_R2], normX[ID_R2], normY[ID_R2], triggerW, triggerH, availW, availH);
        setCenteredRect(groupRects[ID_R1], normX[ID_R1], normY[ID_R1], bumperW, bumperH, availW, availH);

        setCenteredRect(groupRects[ID_LSTICK], normX[ID_LSTICK], normY[ID_LSTICK], stickSize, stickSize, availW, availH);
        setCenteredRect(groupRects[ID_DPAD], normX[ID_DPAD], normY[ID_DPAD], dpadSize, dpadSize, availW, availH);
        setCenteredRect(groupRects[ID_FACE], normX[ID_FACE], normY[ID_FACE], faceSize, faceSize, availW, availH);
        setCenteredRect(groupRects[ID_RSTICK], normX[ID_RSTICK], normY[ID_RSTICK], stickSize, stickSize, availW, availH);

        setCenteredRect(groupRects[ID_CENTER_BAR], normX[ID_CENTER_BAR], normY[ID_CENTER_BAR], barW, barH, availW, availH);
        setCenteredRect(groupRects[ID_L3], normX[ID_L3], normY[ID_L3], l3r3W, l3r3H, availW, availH);
        setCenteredRect(groupRects[ID_R3], normX[ID_R3], normY[ID_R3], l3r3W, l3r3H, availW, availH);

        // Sub-rects inside CENTER_BAR: [SELECT] [Eclipse Ring] [START] [L3·R3]
        RectF bar = groupRects[ID_CENTER_BAR];
        float bPad = dp(4) * scale;
        float selW = dp(66) * scale;
        float ringS = barH - dp(2) * scale;
        float stW = dp(62) * scale;
        float togW = bar.width() - bPad * 2f - selW - ringS - stW - dp(12) * scale;

        float curX = bar.left + bPad;
        selectRect.set(curX, bar.top + bPad, curX + selW, bar.bottom - bPad);
        curX += selW + dp(4) * scale;
        eclipseRect.set(curX, bar.centerY() - ringS / 2f, curX + ringS, bar.centerY() + ringS / 2f);
        curX += ringS + dp(4) * scale;
        startRect.set(curX, bar.top + bPad, curX + stW, bar.bottom - bPad);
        curX += stW + dp(4) * scale;
        l3r3ToggleRect.set(curX, bar.top + bPad, curX + Math.max(dp(44) * scale, togW), bar.bottom - bPad);

        // Edit-mode top toolbar
        float tbW = Math.min(w * 0.78f, dp(390));
        float tbH = dp(40);
        float tbLeft = (w - tbW) / 2f;
        float tbTop = safeTop + dp(10);
        editBannerRect.set(tbLeft, tbTop, tbLeft + tbW, tbTop + tbH);
        float btnH = dp(28);
        float btnY = tbTop + (tbH - btnH) / 2f;
        editSaveRect.set(editBannerRect.right - dp(76), btnY, editBannerRect.right - dp(8), btnY + btnH);
        editResetRect.set(editSaveRect.left - dp(74), btnY, editSaveRect.left - dp(6), btnY + btnH);
    }

    private void setCenteredRect(RectF out, float nx, float ny, float rw, float rh, float availW, float availH) {
        float cx = safeLeft + nx * availW;
        float cy = safeTop + ny * availH;
        // Clamp so the control never falls off-screen
        cx = clamp(cx, safeLeft + rw / 2f, safeLeft + availW - rw / 2f);
        cy = clamp(cy, safeTop + rh / 2f, safeTop + availH - rh / 2f);
        out.set(cx - rw / 2f, cy - rh / 2f, cx + rw / 2f, cy + rh / 2f);
    }

    private int alphaOf(int baseAlpha) {
        return clampInt(Math.round(baseAlpha * (opacityPercent / 100f)), 0, 255);
    }

    private int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (clampInt(alpha, 0, 255) << 24);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0 || getHeight() == 0) return;
        if (groupRects[ID_LSTICK].isEmpty()) computeLayout(getWidth(), getHeight());

        // Shoulder triggers & bumpers
        drawTrigger(canvas, groupRects[ID_L2], "L2", l2Down, COL_CYAN, true);
        drawBumper(canvas, groupRects[ID_L1], "L1", l1Down, COL_CYAN);
        drawTrigger(canvas, groupRects[ID_R2], "R2", r2Down, COL_AMBER, false);
        drawBumper(canvas, groupRects[ID_R1], "R1", r1Down, COL_AMBER);

        // Analog sticks
        drawAnalogStick(canvas, groupRects[ID_LSTICK], lStickNormX, lStickNormY, lStickPointerId != -1, COL_CYAN);
        drawAnalogStick(canvas, groupRects[ID_RSTICK], rStickNormX, rStickNormY, rStickPointerId != -1, COL_CYAN);

        // Sculpted 4-way D-Pad
        drawDpad(canvas, groupRects[ID_DPAD]);

        // Face buttons diamond (Xbox Y/X/B/A or PlayStation symbols)
        drawFaceButtons(canvas, groupRects[ID_FACE]);

        // Bottom-center pill bar (SELECT · Eclipse · START · L3·R3)
        drawCenterBar(canvas);

        // Optional L3 / R3 pills (hidden by default)
        if (showL3R3 || editMode) {
            drawMiniPillButton(canvas, groupRects[ID_L3], "L3", l3Down, COL_CYAN, !showL3R3);
            drawMiniPillButton(canvas, groupRects[ID_R3], "R3", r3Down, COL_AMBER, !showL3R3);
        }

        if (editMode) {
            drawEditModeOverlay(canvas);
        }
    }

    private void drawTrigger(Canvas canvas, RectF rect, String label, boolean pressed, int accent, boolean slantLeft) {
        float h = rect.height();
        float slant = h * 0.24f;
        tmpPath.reset();
        float r = dp(9);
        if (slantLeft) {
            tmpPath.moveTo(rect.left + r, rect.top);
            tmpPath.lineTo(rect.right - r, rect.top);
            tmpPath.quadTo(rect.right, rect.top, rect.right - slant * 0.35f, rect.top + r);
            tmpPath.lineTo(rect.right - slant, rect.bottom - r * 0.6f);
            tmpPath.quadTo(rect.right - slant - r * 0.3f, rect.bottom, rect.right - slant - r, rect.bottom);
            tmpPath.lineTo(rect.left + r, rect.bottom);
            tmpPath.quadTo(rect.left, rect.bottom, rect.left, rect.bottom - r);
            tmpPath.lineTo(rect.left, rect.top + r);
            tmpPath.quadTo(rect.left, rect.top, rect.left + r, rect.top);
        } else {
            tmpPath.moveTo(rect.left + r, rect.top);
            tmpPath.lineTo(rect.right - r, rect.top);
            tmpPath.quadTo(rect.right, rect.top, rect.right, rect.top + r);
            tmpPath.lineTo(rect.right, rect.bottom - r);
            tmpPath.quadTo(rect.right, rect.bottom, rect.right - r, rect.bottom);
            tmpPath.lineTo(rect.left + slant + r, rect.bottom);
            tmpPath.quadTo(rect.left + slant + r * 0.3f, rect.bottom, rect.left + slant, rect.bottom - r * 0.6f);
            tmpPath.lineTo(rect.left + slant * 0.35f, rect.top + r);
            tmpPath.quadTo(rect.left, rect.top, rect.left + r, rect.top);
        }
        tmpPath.close();

        if (pressed) {
            glowPaint.setShader(new RadialGradient(
                    rect.centerX(), rect.centerY(), rect.width() * 0.65f,
                    withAlpha(accent, alphaOf(135)), withAlpha(accent, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect.left - dp(6), rect.top - dp(6), rect.right + dp(6), rect.bottom + dp(6),
                    dp(14), dp(14), glowPaint);
            glowPaint.setShader(null);
        }

        fillPaint.setShader(new LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                withAlpha(pressed ? accent : COL_GLASS_CARD, alphaOf(pressed ? 110 : 185)),
                withAlpha(COL_GLASS_BG, alphaOf(pressed ? 200 : 195)),
                Shader.TileMode.CLAMP));
        canvas.drawPath(tmpPath, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setColor(withAlpha(accent, alphaOf(pressed ? 255 : 210)));
        strokePaint.setStrokeWidth(dp(pressed ? 2.2f : 1.5f));
        canvas.drawPath(tmpPath, strokePaint);

        textPaint.setTextSize(h * 0.44f);
        textPaint.setColor(withAlpha(COL_TEXT, alphaOf(pressed ? 255 : 235)));
        drawCenteredText(canvas, label, rect.centerX() + (slantLeft ? -slant * 0.18f : slant * 0.18f), rect.centerY());
    }

    private void drawBumper(Canvas canvas, RectF rect, String label, boolean pressed, int accent) {
        float r = dp(8);
        fillPaint.setColor(withAlpha(pressed ? accent : COL_GLASS_CARD, alphaOf(pressed ? 105 : 170)));
        canvas.drawRoundRect(rect, r, r, fillPaint);
        strokePaint.setColor(withAlpha(pressed ? accent : COL_BORDER_SOFT, alphaOf(pressed ? 255 : 165)));
        strokePaint.setStrokeWidth(dp(pressed ? 2f : 1.15f));
        canvas.drawRoundRect(rect, r, r, strokePaint);

        textPaint.setTextSize(rect.height() * 0.46f);
        textPaint.setColor(withAlpha(COL_TEXT, alphaOf(pressed ? 255 : 225)));
        drawCenteredText(canvas, label, rect.centerX(), rect.centerY());
    }

    private void drawAnalogStick(Canvas canvas, RectF rect, float nx, float ny, boolean active, int accent) {
        float cx = rect.centerX();
        float cy = rect.centerY();
        float outerR = rect.width() / 2f;
        float knobR = outerR * 0.42f;
        float maxTravel = outerR - knobR * 0.72f;

        // Outer glass base disc
        fillPaint.setShader(new RadialGradient(
                cx, cy, outerR,
                withAlpha(COL_GLASS_BG, alphaOf(175)),
                withAlpha(COL_GLASS_CARD, alphaOf(120)),
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, outerR, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setColor(withAlpha(active ? accent : COL_BORDER_SOFT, alphaOf(active ? 225 : 150)));
        strokePaint.setStrokeWidth(dp(active ? 1.8f : 1.15f));
        canvas.drawCircle(cx, cy, outerR, strokePaint);

        // Inner subtle travel guide ring
        strokePaint.setColor(withAlpha(accent, alphaOf(active ? 120 : 48)));
        strokePaint.setStrokeWidth(dp(1f));
        canvas.drawCircle(cx, cy, outerR * 0.66f, strokePaint);

        // Active glow beneath thumb
        float kx = cx + nx * maxTravel;
        float ky = cy - ny * maxTravel; // ny is +1 UP, screen Y is +1 DOWN
        if (active) {
            glowPaint.setShader(new RadialGradient(
                    kx, ky, knobR * 1.45f,
                    withAlpha(accent, alphaOf(140)),
                    withAlpha(accent, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(kx, ky, knobR * 1.45f, glowPaint);
            glowPaint.setShader(null);
        }

        // Thumbstick cap
        fillPaint.setShader(new RadialGradient(
                kx - knobR * 0.22f, ky - knobR * 0.22f, knobR * 1.25f,
                withAlpha(active ? 0xFF283A5A : 0xFF1F2D47, alphaOf(225)),
                withAlpha(COL_GLASS_BG, alphaOf(235)),
                Shader.TileMode.CLAMP));
        canvas.drawCircle(kx, ky, knobR, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setColor(withAlpha(active ? accent : 0xFF94A3B8, alphaOf(active ? 255 : 175)));
        strokePaint.setStrokeWidth(dp(active ? 2f : 1.2f));
        canvas.drawCircle(kx, ky, knobR, strokePaint);

        // Center recessed dimple
        strokePaint.setColor(withAlpha(active ? accent : COL_BORDER_SOFT, alphaOf(active ? 180 : 90)));
        strokePaint.setStrokeWidth(dp(1f));
        canvas.drawCircle(kx, ky, knobR * 0.56f, strokePaint);
    }

    private void drawDpad(Canvas canvas, RectF rect) {
        float cx = rect.centerX();
        float cy = rect.centerY();
        float outerR = rect.width() / 2f;

        // Disc background
        fillPaint.setColor(withAlpha(COL_GLASS_BG, alphaOf(165)));
        canvas.drawCircle(cx, cy, outerR, fillPaint);
        strokePaint.setColor(withAlpha(COL_BORDER_SOFT, alphaOf(140)));
        strokePaint.setStrokeWidth(dp(1.15f));
        canvas.drawCircle(cx, cy, outerR, strokePaint);

        float dist = outerR * 0.56f;
        float btnR = outerR * 0.26f;

        drawDpadArrow(canvas, cx, cy - dist, btnR, 0, (dpadFlags & ControllerPacket.UP_FLAG) != 0);
        drawDpadArrow(canvas, cx, cy + dist, btnR, 180, (dpadFlags & ControllerPacket.DOWN_FLAG) != 0);
        drawDpadArrow(canvas, cx - dist, cy, btnR, -90, (dpadFlags & ControllerPacket.LEFT_FLAG) != 0);
        drawDpadArrow(canvas, cx + dist, cy, btnR, 90, (dpadFlags & ControllerPacket.RIGHT_FLAG) != 0);
    }

    private void drawDpadArrow(Canvas canvas, float cx, float cy, float r, float angleDeg, boolean pressed) {
        fillPaint.setColor(withAlpha(pressed ? COL_CYAN : 0xFF1A2740, alphaOf(pressed ? 115 : 195)));
        canvas.drawCircle(cx, cy, r, fillPaint);
        strokePaint.setColor(withAlpha(pressed ? COL_CYAN : COL_BORDER_SOFT, alphaOf(pressed ? 255 : 145)));
        strokePaint.setStrokeWidth(dp(pressed ? 1.8f : 1f));
        canvas.drawCircle(cx, cy, r, strokePaint);

        canvas.save();
        canvas.rotate(angleDeg, cx, cy);
        float ts = r * 0.42f;
        tmpPath.reset();
        tmpPath.moveTo(cx, cy - ts * 0.85f);
        tmpPath.lineTo(cx - ts * 0.85f, cy + ts * 0.65f);
        tmpPath.lineTo(cx + ts * 0.85f, cy + ts * 0.65f);
        tmpPath.close();
        fillPaint.setColor(withAlpha(COL_TEXT, alphaOf(pressed ? 255 : 220)));
        canvas.drawPath(tmpPath, fillPaint);
        canvas.restore();
    }

    private void drawFaceButtons(Canvas canvas, RectF rect) {
        float cx = rect.centerX();
        float cy = rect.centerY();
        float outerR = rect.width() / 2f;

        // Subtle outer glass disc
        fillPaint.setColor(withAlpha(COL_GLASS_BG, alphaOf(130)));
        canvas.drawCircle(cx, cy, outerR, fillPaint);
        strokePaint.setColor(withAlpha(COL_BORDER_SOFT, alphaOf(110)));
        strokePaint.setStrokeWidth(dp(1f));
        canvas.drawCircle(cx, cy, outerR, strokePaint);

        float dist = outerR * 0.56f;
        float btnR = outerR * 0.30f;

        boolean ps = STYLE_PS.equals(buttonStyle);
        // Logical button flags respecting flipFaceButtons
        int topFlag = flipFaceButtons ? ControllerPacket.X_FLAG : ControllerPacket.Y_FLAG;
        int leftFlag = flipFaceButtons ? ControllerPacket.Y_FLAG : ControllerPacket.X_FLAG;
        int rightFlag = flipFaceButtons ? ControllerPacket.A_FLAG : ControllerPacket.B_FLAG;
        int botFlag = flipFaceButtons ? ControllerPacket.B_FLAG : ControllerPacket.A_FLAG;

        String topLbl = ps ? "△" : (flipFaceButtons ? "X" : "Y");
        String leftLbl = ps ? "□" : (flipFaceButtons ? "Y" : "X");
        String rightLbl = ps ? "○" : (flipFaceButtons ? "A" : "B");
        String botLbl = ps ? "×" : (flipFaceButtons ? "B" : "A");

        int topCol = ps ? COL_PS_TRI : COL_XBOX_Y;
        int leftCol = ps ? COL_PS_SQR : COL_XBOX_X;
        int rightCol = ps ? COL_PS_CIR : COL_XBOX_B;
        int botCol = ps ? COL_PS_CRS : COL_XBOX_A;

        drawFaceButton(canvas, cx, cy - dist, btnR, topLbl, topCol, (faceFlags & topFlag) != 0);
        drawFaceButton(canvas, cx - dist, cy, btnR, leftLbl, leftCol, (faceFlags & leftFlag) != 0);
        drawFaceButton(canvas, cx + dist, cy, btnR, rightLbl, rightCol, (faceFlags & rightFlag) != 0);
        drawFaceButton(canvas, cx, cy + dist, btnR, botLbl, botCol, (faceFlags & botFlag) != 0);
    }

    private void drawFaceButton(Canvas canvas, float cx, float cy, float r, String label, int color, boolean pressed) {
        if (pressed) {
            glowPaint.setShader(new RadialGradient(
                    cx, cy, r * 1.5f,
                    withAlpha(color, alphaOf(155)),
                    withAlpha(color, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r * 1.5f, glowPaint);
            glowPaint.setShader(null);
        }

        fillPaint.setColor(withAlpha(pressed ? color : COL_GLASS_CARD, alphaOf(pressed ? 115 : 195)));
        canvas.drawCircle(cx, cy, r, fillPaint);

        strokePaint.setColor(withAlpha(color, alphaOf(pressed ? 255 : 205)));
        strokePaint.setStrokeWidth(dp(pressed ? 2.2f : 1.5f));
        canvas.drawCircle(cx, cy, r, strokePaint);

        textPaint.setTextSize(r * 0.96f);
        textPaint.setColor(withAlpha(COL_TEXT, alphaOf(pressed ? 255 : 240)));
        drawCenteredText(canvas, label, cx, cy);
    }

    private void drawCenterBar(Canvas canvas) {
        RectF bar = groupRects[ID_CENTER_BAR];
        float pillR = bar.height() / 2f;

        fillPaint.setColor(withAlpha(COL_GLASS_BG, alphaOf(180)));
        canvas.drawRoundRect(bar, pillR, pillR, fillPaint);
        strokePaint.setColor(withAlpha(COL_BORDER_SOFT, alphaOf(140)));
        strokePaint.setStrokeWidth(dp(1.1f));
        canvas.drawRoundRect(bar, pillR, pillR, strokePaint);

        // SELECT
        drawBarPill(canvas, selectRect, "SELECT", selectDown, COL_CYAN);

        // START
        drawBarPill(canvas, startRect, "START", startDown, COL_CYAN);

        // L3·R3 toggle chip
        drawBarPill(canvas, l3r3ToggleRect, "L3·R3", showL3R3, COL_AMBER);

        // Eclipse glowing cyan-amber ring button (tap = Quick Menu, hold = Guide)
        float ecx = eclipseRect.centerX();
        float ecy = eclipseRect.centerY();
        float er = eclipseRect.height() / 2f;

        if (eclipseDown || guidePulseActive) {
            glowPaint.setShader(new RadialGradient(
                    ecx, ecy, er * 1.6f,
                    withAlpha(guidePulseActive ? COL_AMBER : COL_CYAN, alphaOf(165)),
                    withAlpha(COL_CYAN, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(ecx, ecy, er * 1.6f, glowPaint);
            glowPaint.setShader(null);
        }

        fillPaint.setColor(withAlpha(COL_GLASS_CARD, alphaOf(225)));
        canvas.drawCircle(ecx, ecy, er, fillPaint);

        // Dual cyan -> amber gradient ring
        strokePaint.setShader(new SweepGradient(ecx, ecy,
                new int[]{
                        withAlpha(COL_CYAN, alphaOf(255)),
                        withAlpha(COL_CYAN, alphaOf(220)),
                        withAlpha(COL_AMBER, alphaOf(245)),
                        withAlpha(COL_AMBER, alphaOf(200)),
                        withAlpha(COL_CYAN, alphaOf(255))
                },
                new float[]{0f, 0.35f, 0.55f, 0.85f, 1f}));
        strokePaint.setStrokeWidth(dp(eclipseDown || guidePulseActive ? 3f : 2.3f));
        canvas.drawCircle(ecx, ecy, er - dp(1.5f), strokePaint);
        strokePaint.setShader(null);

        // Subtle inner core ring
        strokePaint.setColor(withAlpha(COL_TEXT, alphaOf(40)));
        strokePaint.setStrokeWidth(dp(0.8f));
        canvas.drawCircle(ecx, ecy, er * 0.62f, strokePaint);
    }

    private void drawBarPill(Canvas canvas, RectF r, String label, boolean active, int accent) {
        float rad = r.height() / 2f;
        fillPaint.setColor(withAlpha(active ? accent : COL_GLASS_CARD, alphaOf(active ? 85 : 155)));
        canvas.drawRoundRect(r, rad, rad, fillPaint);
        strokePaint.setColor(withAlpha(active ? accent : COL_BORDER_SOFT, alphaOf(active ? 245 : 110)));
        strokePaint.setStrokeWidth(dp(active ? 1.5f : 0.9f));
        canvas.drawRoundRect(r, rad, rad, strokePaint);

        textPaint.setTextSize(r.height() * 0.38f);
        textPaint.setColor(withAlpha(active ? COL_TEXT : COL_MUTED, alphaOf(active ? 255 : 230)));
        drawCenteredText(canvas, label, r.centerX(), r.centerY());
    }

    private void drawMiniPillButton(Canvas canvas, RectF r, String label, boolean pressed, int accent, boolean ghost) {
        int mult = ghost ? 65 : 100;
        float rad = r.height() / 2f;
        fillPaint.setColor(withAlpha(pressed ? accent : COL_GLASS_CARD, alphaOf((pressed ? 110 : 180) * mult / 100)));
        canvas.drawRoundRect(r, rad, rad, fillPaint);
        strokePaint.setColor(withAlpha(pressed ? accent : accent, alphaOf((pressed ? 255 : 190) * mult / 100)));
        strokePaint.setStrokeWidth(dp(pressed ? 2f : 1.3f));
        canvas.drawRoundRect(r, rad, rad, strokePaint);

        textPaint.setTextSize(r.height() * 0.44f);
        textPaint.setColor(withAlpha(COL_TEXT, alphaOf((pressed ? 255 : 230) * mult / 100)));
        drawCenteredText(canvas, label, r.centerX(), r.centerY());
    }

    private void drawEditModeOverlay(Canvas canvas) {
        for (int i = 0; i < GROUP_COUNT; i++) {
            RectF r = groupRects[i];
            if (i == dragGroupId) {
                fillPaint.setColor(0x2822D3EE);
                canvas.drawRoundRect(r, dp(10), dp(10), fillPaint);
            }
            canvas.drawRoundRect(r, dp(10), dp(10), editDashPaint);
        }

        // Top banner
        fillPaint.setColor(0xE80A101D);
        canvas.drawRoundRect(editBannerRect, dp(12), dp(12), fillPaint);
        strokePaint.setColor(0xCC22D3EE);
        strokePaint.setStrokeWidth(dp(1.25f));
        canvas.drawRoundRect(editBannerRect, dp(12), dp(12), strokePaint);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(11.5f));
        textPaint.setColor(COL_TEXT);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float ty = editBannerRect.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText("Arraste para reposicionar", editBannerRect.left + dp(12), ty, textPaint);
        textPaint.setTextAlign(Paint.Align.CENTER);

        // Reset button
        fillPaint.setColor(0xFF1B2A44);
        canvas.drawRoundRect(editResetRect, dp(8), dp(8), fillPaint);
        strokePaint.setColor(0x8894A3B8);
        strokePaint.setStrokeWidth(dp(1f));
        canvas.drawRoundRect(editResetRect, dp(8), dp(8), strokePaint);
        textPaint.setTextSize(dp(11f));
        textPaint.setColor(COL_TEXT);
        drawCenteredText(canvas, "Resetar", editResetRect.centerX(), editResetRect.centerY());

        // Save button
        fillPaint.setColor(COL_CYAN);
        canvas.drawRoundRect(editSaveRect, dp(8), dp(8), fillPaint);
        textPaint.setTextSize(dp(11f));
        textPaint.setColor(COL_GLASS_BG);
        drawCenteredText(canvas, "Salvar", editSaveRect.centerX(), editSaveRect.centerY());
    }

    private void drawCenteredText(Canvas canvas, String text, float cx, float cy) {
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getVisibility() != VISIBLE) return false;

        if (editMode) {
            return handleEditTouch(event);
        }

        int action = event.getActionMasked();
        int actionIdx = event.getActionIndex();
        int pointerId = event.getPointerId(actionIdx);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = event.getX(actionIdx);
                float y = event.getY(actionIdx);
                int hit = hitTestGroup(x, y);
                if (hit == ID_NONE) {
                    // Pass empty-area touch through to stream/mouse
                    return action != MotionEvent.ACTION_DOWN;
                }
                pointerToGroup.put(pointerId, hit);
                handleGroupDown(pointerId, hit, x, y);
                emitInputState(false);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pointerToGroup.isEmpty()) return false;
                boolean changed = false;
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int pid = event.getPointerId(i);
                    Integer gid = pointerToGroup.get(pid);
                    if (gid == null) continue;
                    if (handleGroupMove(pid, gid, event.getX(i), event.getY(i))) {
                        changed = true;
                    }
                }
                if (changed) {
                    emitInputState(false);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                Integer gid = pointerToGroup.remove(pointerId);
                if (gid != null) {
                    handleGroupUp(pointerId, gid);
                    emitInputState(false);
                    invalidate();
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseAllInputs();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private boolean handleEditTouch(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        float availW = Math.max(1f, getWidth() - safeLeft - safeRight);
        float availH = Math.max(1f, getHeight() - safeTop - safeBottom);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (editSaveRect.contains(x, y)) {
                    setEditMode(false);
                    return true;
                }
                if (editResetRect.contains(x, y)) {
                    resetLayout();
                    return true;
                }
                for (int i = GROUP_COUNT - 1; i >= 0; i--) {
                    if (groupRects[i].contains(x, y)) {
                        dragGroupId = i;
                        dragOffsetX = x - groupRects[i].centerX();
                        dragOffsetY = y - groupRects[i].centerY();
                        invalidate();
                        return true;
                    }
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragGroupId != ID_NONE) {
                    float cx = x - dragOffsetX;
                    float cy = y - dragOffsetY;
                    normX[dragGroupId] = clamp((cx - safeLeft) / availW, 0.04f, 0.96f);
                    normY[dragGroupId] = clamp((cy - safeTop) / availH, 0.06f, 0.94f);
                    computeLayout(getWidth(), getHeight());
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragGroupId = ID_NONE;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private int hitTestGroup(float x, float y) {
        float slop = dp(6);
        // Check center bar first so it's always crisp
        if (containsWithSlop(groupRects[ID_CENTER_BAR], x, y, slop)) return ID_CENTER_BAR;
        if (showL3R3) {
            if (containsWithSlop(groupRects[ID_L3], x, y, slop)) return ID_L3;
            if (containsWithSlop(groupRects[ID_R3], x, y, slop)) return ID_R3;
        }
        int[] order = {ID_L2, ID_L1, ID_R2, ID_R1, ID_LSTICK, ID_RSTICK, ID_DPAD, ID_FACE};
        for (int id : order) {
            if (containsWithSlop(groupRects[id], x, y, slop)) {
                return id;
            }
        }
        return ID_NONE;
    }

    private boolean containsWithSlop(RectF r, float x, float y, float slop) {
        return x >= r.left - slop && x <= r.right + slop && y >= r.top - slop && y <= r.bottom + slop;
    }

    private void handleGroupDown(int pid, int gid, float x, float y) {
        switch (gid) {
            case ID_L2:
                l2Down = true;
                triggerHaptic();
                break;
            case ID_L1:
                l1Down = true;
                triggerHaptic();
                break;
            case ID_R2:
                r2Down = true;
                triggerHaptic();
                break;
            case ID_R1:
                r1Down = true;
                triggerHaptic();
                break;
            case ID_L3:
                l3Down = true;
                triggerHaptic();
                break;
            case ID_R3:
                r3Down = true;
                triggerHaptic();
                break;
            case ID_LSTICK:
                lStickPointerId = pid;
                updateStick(true, x, y);
                break;
            case ID_RSTICK:
                rStickPointerId = pid;
                updateStick(false, x, y);
                break;
            case ID_DPAD:
                dpadFlags = computeDpadFlags(x, y);
                if (dpadFlags != 0) triggerHaptic();
                break;
            case ID_FACE:
                faceFlags = computeFaceFlags(x, y);
                if (faceFlags != 0) triggerHaptic();
                break;
            case ID_CENTER_BAR: {
                int sub = hitTestCenterBar(x, y);
                pointerToBarSub.put(pid, sub);
                if (sub == BAR_SELECT) {
                    selectDown = true;
                    triggerHaptic();
                } else if (sub == BAR_START) {
                    startDown = true;
                    triggerHaptic();
                } else if (sub == BAR_ECLIPSE) {
                    eclipseDown = true;
                    handler.removeCallbacks(guideLongPressRunnable);
                    handler.postDelayed(guideLongPressRunnable, GUIDE_LONG_PRESS_MS);
                    triggerHaptic();
                } else if (sub == BAR_L3R3_TOGGLE) {
                    triggerHaptic();
                    setShowL3R3(!showL3R3);
                    if (listener != null) listener.onShowL3R3Changed(showL3R3);
                }
                break;
            }
        }
    }

    private boolean handleGroupMove(int pid, int gid, float x, float y) {
        switch (gid) {
            case ID_LSTICK:
                if (pid == lStickPointerId) {
                    updateStick(true, x, y);
                    return true;
                }
                return false;
            case ID_RSTICK:
                if (pid == rStickPointerId) {
                    updateStick(false, x, y);
                    return true;
                }
                return false;
            case ID_DPAD: {
                int next = computeDpadFlags(x, y);
                if (next != dpadFlags) {
                    dpadFlags = next;
                    if (next != 0) triggerHaptic();
                    return true;
                }
                return false;
            }
            case ID_FACE: {
                int next = computeFaceFlags(x, y);
                if (next != faceFlags) {
                    faceFlags = next;
                    if (next != 0) triggerHaptic();
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    private void handleGroupUp(int pid, int gid) {
        switch (gid) {
            case ID_L2:
                l2Down = false;
                break;
            case ID_L1:
                l1Down = false;
                break;
            case ID_R2:
                r2Down = false;
                break;
            case ID_R1:
                r1Down = false;
                break;
            case ID_L3:
                l3Down = false;
                break;
            case ID_R3:
                r3Down = false;
                break;
            case ID_LSTICK:
                if (pid == lStickPointerId) {
                    lStickPointerId = -1;
                    lStickNormX = 0f;
                    lStickNormY = 0f;
                }
                break;
            case ID_RSTICK:
                if (pid == rStickPointerId) {
                    rStickPointerId = -1;
                    rStickNormX = 0f;
                    rStickNormY = 0f;
                }
                break;
            case ID_DPAD:
                dpadFlags = 0;
                break;
            case ID_FACE:
                faceFlags = 0;
                break;
            case ID_CENTER_BAR: {
                Integer sub = pointerToBarSub.remove(pid);
                if (sub != null) {
                    if (sub == BAR_SELECT) {
                        selectDown = false;
                    } else if (sub == BAR_START) {
                        startDown = false;
                    } else if (sub == BAR_ECLIPSE) {
                        handler.removeCallbacks(guideLongPressRunnable);
                        boolean wasShortTap = eclipseDown;
                        eclipseDown = false;
                        if (wasShortTap && listener != null) {
                            listener.onOpenMenu();
                        }
                    }
                }
                break;
            }
        }
    }

    private int hitTestCenterBar(float x, float y) {
        if (containsWithSlop(selectRect, x, y, dp(4))) return BAR_SELECT;
        if (containsWithSlop(eclipseRect, x, y, dp(4))) return BAR_ECLIPSE;
        if (containsWithSlop(startRect, x, y, dp(4))) return BAR_START;
        if (containsWithSlop(l3r3ToggleRect, x, y, dp(4))) return BAR_L3R3_TOGGLE;
        return BAR_NONE;
    }

    private void updateStick(boolean left, float x, float y) {
        RectF r = groupRects[left ? ID_LSTICK : ID_RSTICK];
        float outerR = r.width() / 2f;
        float maxTravel = Math.max(1f, outerR * 0.70f);
        float dx = x - r.centerX();
        float dy = -(y - r.centerY()); // +Y is UP for Moonlight/XInput
        float dist = (float) Math.hypot(dx, dy);
        if (dist > maxTravel) {
            dx = dx / dist * maxTravel;
            dy = dy / dist * maxTravel;
        }
        float nx = dx / maxTravel;
        float ny = dy / maxTravel;
        // Small inner deadzone (8%)
        if (Math.hypot(nx, ny) < 0.08f) {
            nx = 0f;
            ny = 0f;
        }
        if (left) {
            lStickNormX = nx;
            lStickNormY = ny;
        } else {
            rStickNormX = nx;
            rStickNormY = ny;
        }
    }

    private int computeDpadFlags(float x, float y) {
        RectF r = groupRects[ID_DPAD];
        float dx = x - r.centerX();
        float dy = y - r.centerY();
        float dist = (float) Math.hypot(dx, dy);
        if (dist < r.width() * 0.14f) return 0;
        double deg = Math.toDegrees(Math.atan2(dy, dx)); // 0=right, 90=down, -90=up, +-180=left
        int flags = 0;
        if (deg >= -157.5 && deg <= -22.5) flags |= ControllerPacket.UP_FLAG;
        if (deg >= 22.5 && deg <= 157.5) flags |= ControllerPacket.DOWN_FLAG;
        if (deg >= -67.5 && deg <= 67.5) flags |= ControllerPacket.RIGHT_FLAG;
        if (deg >= 112.5 || deg <= -112.5) flags |= ControllerPacket.LEFT_FLAG;
        return flags;
    }

    private int computeFaceFlags(float x, float y) {
        RectF r = groupRects[ID_FACE];
        float dx = x - r.centerX();
        float dy = y - r.centerY();
        if (Math.hypot(dx, dy) < r.width() * 0.12f) return 0;

        int topFlag = flipFaceButtons ? ControllerPacket.X_FLAG : ControllerPacket.Y_FLAG;
        int leftFlag = flipFaceButtons ? ControllerPacket.Y_FLAG : ControllerPacket.X_FLAG;
        int rightFlag = flipFaceButtons ? ControllerPacket.A_FLAG : ControllerPacket.B_FLAG;
        int botFlag = flipFaceButtons ? ControllerPacket.B_FLAG : ControllerPacket.A_FLAG;

        if (Math.abs(dx) > Math.abs(dy)) {
            return dx > 0 ? rightFlag : leftFlag;
        } else {
            return dy > 0 ? botFlag : topFlag;
        }
    }

    private void emitInputState(boolean force) {
        if (listener == null) return;

        int flags = dpadFlags | faceFlags;
        if (l1Down) flags |= ControllerPacket.LB_FLAG;
        if (r1Down) flags |= ControllerPacket.RB_FLAG;
        if (l3Down) flags |= ControllerPacket.LS_CLK_FLAG;
        if (r3Down) flags |= ControllerPacket.RS_CLK_FLAG;
        if (selectDown) flags |= ControllerPacket.BACK_FLAG;
        if (startDown) flags |= ControllerPacket.PLAY_FLAG;
        if (guidePulseActive) flags |= ControllerPacket.SPECIAL_BUTTON_FLAG;

        short lsX = (short) Math.round(clamp(lStickNormX, -1f, 1f) * 0x7FFE);
        short lsY = (short) Math.round(clamp(lStickNormY, -1f, 1f) * 0x7FFE);
        short rsX = (short) Math.round(clamp(rStickNormX, -1f, 1f) * 0x7FFE);
        short rsY = (short) Math.round(clamp(rStickNormY, -1f, 1f) * 0x7FFE);
        byte lt = l2Down ? (byte) 0xFF : (byte) 0;
        byte rt = r2Down ? (byte) 0xFF : (byte) 0;

        if (!force && flags == lastButtonFlags
                && lsX == lastLsX && lsY == lastLsY
                && rsX == lastRsX && rsY == lastRsY
                && lt == lastLt && rt == lastRt) {
            return;
        }

        lastButtonFlags = flags;
        lastLsX = lsX;
        lastLsY = lsY;
        lastRsX = rsX;
        lastRsY = rsY;
        lastLt = lt;
        lastRt = rt;
        listener.onInputStateChanged(flags, lsX, lsY, rsX, rsY, lt, rt);
    }

    private void triggerHaptic() {
        if (!vibrateEnabled) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator != null && hapticEffect != null) {
                vibrator.vibrate(hapticEffect);
            } else {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
        } catch (Exception ignored) {
        }
    }

    private float dp(float v) {
        return v * density;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
