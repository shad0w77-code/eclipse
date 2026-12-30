package com.limelight.ui;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import com.limelight.binding.video.PcCloudOverlay;
import com.limelight.binding.video.PcCloudStats;

import java.util.Locale;

/**
 * Hardware-accelerated custom canvas overlay matching the Eclipse PS5 translucent
 * glass HUD: Minimal pill (236x40), Compact centered bar (680x40), and Detailed
 * dashboard (540x212/228) with 4 metric tiles and a 30 s frametime area curve.
 */
public class EclipseOverlayView extends View {
    public static final int[] SCALE_PRESETS = {75, 90, 100, 115, 130, 150};
    public static final int DEFAULT_SCALE_PERCENT = 100;

    private static final float LOGICAL_MIN_W = 236f;
    private static final float LOGICAL_MIN_HDR_W = 278f;
    private static final float LOGICAL_COMPACT_W = 680f;
    private static final float LOGICAL_BAR_H = 40f;
    private static final float LOGICAL_DETAIL_W = 540f;
    private static final float LOGICAL_DETAIL_H = 212f;
    private static final float LOGICAL_DETAIL_FOOTER_H = 228f;

    private static final int CARD_TOP = 0xE40D1424;
    private static final int CARD_BOT = 0xEE070B16;
    private static final int CARD_RIM = 0xC3445C86;
    private static final int TILE_TOP = 0xDE162138;
    private static final int TILE_BOT = 0xE40F182A;
    private static final int TILE_RIM = 0xAF34486C;
    private static final int GRAPH_BG = 0xC80A1120;
    private static final int GRAPH_RIM = 0x7832466B;

    private static final int WHITE = 0xFFF8FAFC;
    private static final int MUTED = 0xFF94A3B8;
    private static final int CYAN = 0xFF38E0F4;
    private static final int OK_COL = 0xFF4ADE80;
    private static final int WARN_COL = 0xFFFBBF24;
    private static final int BAD_COL = 0xFFF87171;
    private static final int DIVIDER = 0xA0384C6E;

    private static final int CHIP_CODEC_BG = 0xE60E3A4E;
    private static final int CHIP_CODEC_STROKE = 0xAF22D3EE;
    private static final int CHIP_CODEC_TXT = 0xFF67E8F9;

    private static final int CHIP_HDR_BG = 0xE6482E0E;
    private static final int CHIP_HDR_STROKE = 0xB9F59E0B;
    private static final int CHIP_HDR_TXT = 0xFFFCD34D;

    private static final int CHIP_RES_BG = 0xE61C2842;
    private static final int CHIP_RES_STROKE = 0xBE485C82;
    private static final int CHIP_RES_TXT = 0xFFCBD5E1;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint graphLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint graphFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF cardRect = new RectF();
    private final RectF tileRect = new RectF();
    private final RectF graphRect = new RectF();
    private final RectF chipRect = new RectF();
    private final Path graphLinePath = new Path();
    private final Path graphAreaPath = new Path();
    private final DashPathEffect targetDash = new DashPathEffect(new float[]{4f, 4f}, 0f);
    private final float[] gapHistory = new float[30];

    private Typeface tfBold;
    private Typeface tfRegular;

    private PcCloudOverlay controller;
    private PcCloudStats lastStats;
    private int level = PcCloudOverlay.LEVEL_COMPACT;
    private boolean hdr;
    private boolean hadFooter;

    private float logicalW = LOGICAL_COMPACT_W;
    private float logicalH = LOGICAL_BAR_H;
    private float renderScale = 1f;
    private int scalePercent = DEFAULT_SCALE_PERCENT;

    // Cached shaders to avoid per-frame allocations
    private Shader cachedCardShader;
    private float cachedCardH = -1f;
    private Shader cachedTileShader;
    private Shader cachedAccentShader;
    private Shader cachedGraphShader;
    private int cachedGraphColor = 0;
    private float cachedGraphTop = -1f;
    private float cachedGraphBottom = -1f;

    public EclipseOverlayView(Context context) {
        super(context);
        init();
    }

    public EclipseOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public EclipseOverlayView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        tfBold = Typeface.create("sans-serif-medium", Typeface.BOLD);
        tfRegular = Typeface.create("sans-serif", Typeface.NORMAL);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.1f);

        graphLinePaint.setStyle(Paint.Style.STROKE);
        graphLinePaint.setStrokeWidth(1.8f);
        graphLinePaint.setStrokeCap(Paint.Cap.ROUND);
        graphLinePaint.setStrokeJoin(Paint.Join.ROUND);

        graphFillPaint.setStyle(Paint.Style.FILL);

        dashedPaint.setStyle(Paint.Style.STROKE);
        dashedPaint.setStrokeWidth(1f);
        dashedPaint.setColor(0x6494A3B8);
        dashedPaint.setPathEffect(targetDash);

        setClickable(true);
        setFocusable(false);
    }

    public void setOverlayController(PcCloudOverlay controller) {
        this.controller = controller;
        invalidate();
    }

    public void setHdr(boolean hdr) {
        if (this.hdr != hdr) {
            this.hdr = hdr;
            requestLayout();
            invalidate();
        }
    }

    public void setLevel(int level) {
        int clamped = clampLevel(level);
        if (this.level != clamped) {
            this.level = clamped;
            requestLayout();
        }
        invalidate();
    }

    public void setScalePercent(int percent) {
        int clamped = Math.max(75, Math.min(150, percent));
        if (this.scalePercent != clamped) {
            this.scalePercent = clamped;
            requestLayout();
            invalidate();
        }
    }

    public void updateStats(PcCloudStats stats, int level) {
        this.lastStats = stats;
        int clamped = clampLevel(level);
        boolean footerNow = hasFooterInfo();
        boolean needsLayout = (this.level != clamped) || (clamped == PcCloudOverlay.LEVEL_DETAILED && footerNow != hadFooter);
        this.level = clamped;
        this.hadFooter = footerNow;
        if (needsLayout) {
            requestLayout();
        }
        invalidate();
    }

    private static int clampLevel(int lvl) {
        if (lvl <= PcCloudOverlay.LEVEL_MINIMAL) {
            return PcCloudOverlay.LEVEL_MINIMAL;
        }
        if (lvl >= PcCloudOverlay.LEVEL_DETAILED) {
            return PcCloudOverlay.LEVEL_DETAILED;
        }
        return PcCloudOverlay.LEVEL_COMPACT;
    }

    private boolean hasFooterInfo() {
        if (controller == null) {
            return false;
        }
        String net = controller.getNetText();
        String dev = controller.getDeviceText();
        return (net != null && !net.isEmpty()) || (dev != null && !dev.isEmpty());
    }

    private void updateLogicalDimensions() {
        switch (level) {
            case PcCloudOverlay.LEVEL_MINIMAL:
                logicalW = hdr ? LOGICAL_MIN_HDR_W : LOGICAL_MIN_W;
                logicalH = LOGICAL_BAR_H;
                break;
            case PcCloudOverlay.LEVEL_COMPACT:
                logicalW = LOGICAL_COMPACT_W;
                logicalH = LOGICAL_BAR_H;
                break;
            case PcCloudOverlay.LEVEL_DETAILED:
            default:
                logicalW = LOGICAL_DETAIL_W;
                logicalH = hasFooterInfo() ? LOGICAL_DETAIL_FOOTER_H : LOGICAL_DETAIL_H;
                break;
        }
    }

    private boolean isTelevision() {
        Context ctx = getContext();
        if (ctx == null) {
            return false;
        }
        UiModeManager uiMode = (UiModeManager) ctx.getSystemService(Context.UI_MODE_SERVICE);
        if (uiMode != null && uiMode.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true;
        }
        return ctx.getResources().getConfiguration().smallestScreenWidthDp >= 540;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        updateLogicalDimensions();
        float dp = getResources().getDisplayMetrics().density;
        float baseScale = dp * (isTelevision() ? 0.85f : 0.72f) * (scalePercent / 100f);

        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int padH = getPaddingLeft() + getPaddingRight();
        int padV = getPaddingTop() + getPaddingBottom();

        float scale = baseScale;
        if (widthMode != MeasureSpec.UNSPECIFIED && widthSize > padH) {
            float maxScaleW = (float) (widthSize - padH) / logicalW;
            scale = Math.min(scale, maxScaleW);
        }
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        if (heightMode != MeasureSpec.UNSPECIFIED && heightSize > padV) {
            float maxScaleH = (float) (heightSize - padV) / logicalH;
            scale = Math.min(scale, maxScaleH);
        }

        renderScale = Math.max(0.25f, scale);
        int measuredW = Math.round(logicalW * renderScale) + padH;
        int measuredH = Math.round(logicalH * renderScale) + padV;
        setMeasuredDimension(resolveSize(measuredW, widthMeasureSpec), resolveSize(measuredH, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        updateLogicalDimensions();

        int availW = Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight());
        int availH = Math.max(1, getHeight() - getPaddingTop() - getPaddingBottom());
        float drawScale = Math.min(renderScale, Math.min((float) availW / logicalW, (float) availH / logicalH));
        if (drawScale <= 0f) {
            return;
        }

        canvas.save();
        canvas.translate(getPaddingLeft(), getPaddingTop());
        canvas.scale(drawScale, drawScale);

        if (level == PcCloudOverlay.LEVEL_MINIMAL) {
            drawMinimal(canvas);
        } else if (level == PcCloudOverlay.LEVEL_COMPACT) {
            drawCompact(canvas);
        } else {
            drawDetailed(canvas);
        }

        canvas.restore();
    }

    private void drawGlassPanel(Canvas canvas, float w, float h, float radius) {
        if (cachedCardShader == null || Math.abs(cachedCardH - h) > 0.5f) {
            cachedCardShader = new LinearGradient(0f, 0f, 0f, h, CARD_TOP, CARD_BOT, Shader.TileMode.CLAMP);
            cachedCardH = h;
        }
        cardRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        fillPaint.setShader(cachedCardShader);
        canvas.drawRoundRect(cardRect, radius, radius, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setColor(CARD_RIM);
        strokePaint.setStrokeWidth(1.1f);
        canvas.drawRoundRect(cardRect, radius, radius, strokePaint);
    }

    private void drawGlowDot(Canvas canvas, float cx, float cy, float r, int color) {
        int rgb = color & 0x00FFFFFF;
        dotPaint.setColor(rgb | 0x26000000);
        canvas.drawCircle(cx, cy, r * 2.3f, dotPaint);
        dotPaint.setColor(rgb | 0x5A000000);
        canvas.drawCircle(cx, cy, r * 1.45f, dotPaint);
        dotPaint.setColor(color);
        canvas.drawCircle(cx, cy, r, dotPaint);
    }

    private void drawVLine(Canvas canvas, float x, float y, float h) {
        strokePaint.setColor(DIVIDER);
        strokePaint.setStrokeWidth(1f);
        canvas.drawLine(x, y, x, y + h, strokePaint);
    }

    private void drawHLine(Canvas canvas, float x, float y, float w) {
        strokePaint.setColor(0x962E4062);
        strokePaint.setStrokeWidth(1f);
        canvas.drawLine(x, y, x + w, y, strokePaint);
    }

    private void setTextStyle(boolean bold, float size, int color) {
        textPaint.setTypeface(bold ? tfBold : tfRegular);
        textPaint.setTextSize(size);
        textPaint.setColor(color);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private float centeredBaseline(float top, float boxHeight) {
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        return top + boxHeight * 0.5f - (fm.ascent + fm.descent) * 0.5f;
    }

    private float drawPillChipRight(Canvas canvas, float rightX, float topY, float height,
                                    String text, int fillCol, int strokeCol, int textCol) {
        setTextStyle(true, 11.5f, textCol);
        float textW = textPaint.measureText(text);
        float pillW = textW + 18f;
        float left = rightX - pillW;

        chipRect.set(left, topY, rightX, topY + height);
        float r = height * 0.5f;
        fillPaint.setShader(null);
        fillPaint.setColor(fillCol);
        canvas.drawRoundRect(chipRect, r, r, fillPaint);

        strokePaint.setColor(strokeCol);
        strokePaint.setStrokeWidth(1f);
        canvas.drawRoundRect(chipRect, r, r, strokePaint);

        float baseline = centeredBaseline(topY, height);
        canvas.drawText(text, left + 9f, baseline, textPaint);
        return pillW;
    }

    private int healthColor(PcCloudStats s) {
        if (s == null) {
            return WARN_COL;
        }
        int status = overallStatus(s);
        return statusColor(status);
    }

    private int overallStatus(PcCloudStats s) {
        if (s == null) {
            return PcCloudOverlay.STATUS_WARN;
        }
        float totalMs = PcCloudOverlay.estimateTotalLatencyMs(s);
        int stutters = controller != null ? controller.getStuttersLastMinute() : s.stutters;
        int fpsStatus = s.targetFps <= 0 ? PcCloudOverlay.STATUS_OK
                : grade(s.targetFps - s.fps, s.targetFps * 0.05f, s.targetFps * 0.15f);
        int rttStatus = grade(s.rttMs, 15f, 30f);
        int lossStatus = grade(s.lossPct, 0.5f, 2f);
        int stutterStatus = grade(stutters, 2f, 6f);
        int totalStatus = grade(totalMs, 25f, 45f);
        int overall = Math.max(Math.max(fpsStatus, rttStatus), Math.max(lossStatus, stutterStatus));
        return Math.max(overall, totalStatus);
    }

    private static int grade(float value, float warnAbove, float badAbove) {
        if (value > badAbove) return PcCloudOverlay.STATUS_BAD;
        if (value > warnAbove) return PcCloudOverlay.STATUS_WARN;
        return PcCloudOverlay.STATUS_OK;
    }

    private static int statusColor(int status) {
        switch (status) {
            case PcCloudOverlay.STATUS_BAD:
                return BAD_COL;
            case PcCloudOverlay.STATUS_WARN:
                return WARN_COL;
            default:
                return OK_COL;
        }
    }

    private static String shortCodecName(PcCloudStats s) {
        if (s == null || s.codec == null || s.codec.isEmpty()) {
            return "H.264";
        }
        String c = s.codec;
        int space = c.indexOf(' ');
        return space > 0 ? c.substring(0, space) : c;
    }

    private static String resolutionTag(PcCloudStats s) {
        if (s == null || s.resolution == null) {
            return "";
        }
        int xIdx = s.resolution.indexOf('x');
        if (xIdx > 0) {
            try {
                int h = Integer.parseInt(s.resolution.substring(xIdx + 1).trim());
                String res = h >= 2000 ? "4K" : h >= 1400 ? "1440p" : h >= 1000 ? "1080p" : h + "p";
                int tfps = Math.round(s.targetFps);
                return tfps > 0 ? res + " " + tfps + "Hz" : res;
            } catch (NumberFormatException ignored) {
                // Fall through to raw string
            }
        }
        return s.resolution;
    }

    private static String formatMbps(PcCloudStats s) {
        if (s == null) {
            return "-- Mbps";
        }
        float mbps = s.bitrateMbps >= 0f ? s.bitrateMbps : s.targetBitrateMbps;
        if (mbps >= 10f || mbps <= 0f) {
            return String.format(Locale.US, "%d Mbps", Math.round(mbps));
        }
        return String.format(Locale.US, "%.1f Mbps", mbps);
    }

    private void drawMinimal(Canvas canvas) {
        drawGlassPanel(canvas, logicalW, logicalH, 20f);
        PcCloudStats s = lastStats;
        drawGlowDot(canvas, 20f, 20f, 3.8f, healthColor(s));

        if (s == null) {
            setTextStyle(true, 16f, WHITE);
            float base = centeredBaseline(0f, logicalH);
            canvas.drawText("--", 34f, base, textPaint);
            setTextStyle(false, 11.5f, MUTED);
            canvas.drawText("FPS", 56f, base, textPaint);
            drawVLine(canvas, 108f, 10f, 20f);
            setTextStyle(true, 16f, MUTED);
            canvas.drawText("~-- ms", 118f, base, textPaint);
        } else {
            float totalMs = PcCloudOverlay.estimateTotalLatencyMs(s);
            String fpsStr = String.format(Locale.US, "%.1f", s.fps);
            setTextStyle(true, 16.5f, WHITE);
            float base = centeredBaseline(0f, logicalH);
            canvas.drawText(fpsStr, 34f, base, textPaint);
            float fpsW = textPaint.measureText(fpsStr);

            setTextStyle(false, 11.5f, MUTED);
            canvas.drawText("FPS", 38f + fpsW, base, textPaint);

            drawVLine(canvas, 112f, 10f, 20f);
            String msStr = String.format(Locale.US, "~%.0f ms", totalMs);
            setTextStyle(true, 16.5f, statusColor(grade(totalMs, 25f, 45f)));
            canvas.drawText(msStr, 122f, base, textPaint);
        }

        if (hdr) {
            drawPillChipRight(canvas, logicalW - 10f, 9f, 22f, "HDR",
                    CHIP_HDR_BG, CHIP_HDR_STROKE, CHIP_HDR_TXT);
        }
    }

    private void drawCompact(Canvas canvas) {
        drawGlassPanel(canvas, logicalW, logicalH, 14f);
        PcCloudStats s = lastStats;
        drawGlowDot(canvas, 20f, 20f, 3.8f, healthColor(s));

        float rx = logicalW - 12f;
        if (hdr) {
            float cw = drawPillChipRight(canvas, rx, 9f, 22f, "HDR",
                    CHIP_HDR_BG, CHIP_HDR_STROKE, CHIP_HDR_TXT);
            rx -= cw + 6f;
        }
        drawPillChipRight(canvas, rx, 9f, 22f, shortCodecName(s),
                CHIP_CODEC_BG, CHIP_CODEC_STROKE, CHIP_CODEC_TXT);

        setTextStyle(true, 16f, WHITE);
        float base = centeredBaseline(0f, logicalH);

        if (s == null) {
            canvas.drawText("-- FPS", 34f, base, textPaint);
            drawVLine(canvas, 108f, 10f, 20f);
            setTextStyle(false, 13.5f, MUTED);
            canvas.drawText("Aguardando estatísticas...", 120f, base, textPaint);
            return;
        }

        canvas.drawText(String.format(Locale.US, "%d FPS", Math.round(s.fps)), 34f, base, textPaint);

        drawVLine(canvas, 104f, 10f, 20f);
        setTextStyle(true, 16f, WHITE);
        canvas.drawText(formatMbps(s), 116f, base, textPaint);

        drawVLine(canvas, 212f, 10f, 20f);
        String rttStr = String.format(Locale.US, "Rede %d ms", s.rttMs);
        setTextStyle(true, 16f, WHITE);
        canvas.drawText(rttStr, 224f, base, textPaint);

        drawVLine(canvas, 332f, 10f, 20f);
        String decStr = String.format(Locale.US, "Dec %.1f ms", s.decodeMs);
        setTextStyle(true, 16f, CYAN);
        canvas.drawText(decStr, 344f, base, textPaint);

        drawVLine(canvas, 444f, 10f, 20f);
        boolean lossWarn = s.lossPct > 0.5f;
        String lossStr = String.format(Locale.US, "Perda %.1f%%", s.lossPct);
        setTextStyle(true, 16f, lossWarn ? BAD_COL : OK_COL);
        canvas.drawText(lossStr, 456f, base, textPaint);
    }

    private void drawDetailed(Canvas canvas) {
        drawGlassPanel(canvas, logicalW, logicalH, 16f);

        // Top cyan accent line inset cleanly inside corners
        if (cachedAccentShader == null) {
            cachedAccentShader = new LinearGradient(18f, 0f, logicalW - 18f, 0f,
                    0xEB22D3EE, 0xEB38BDF8, Shader.TileMode.CLAMP);
        }
        strokePaint.setShader(cachedAccentShader);
        strokePaint.setStrokeWidth(2f);
        canvas.drawLine(18f, 1.5f, logicalW - 18f, 1.5f, strokePaint);
        strokePaint.setShader(null);

        PcCloudStats s = lastStats;
        drawGlowDot(canvas, 24f, 34f, 4.5f, healthColor(s));

        // Hero FPS block
        String heroStr = s == null ? "--.-" : String.format(Locale.US, "%.1f", s.fps);
        setTextStyle(true, 33f, WHITE);
        canvas.drawText(heroStr, 39f, 46f, textPaint);
        float heroW = textPaint.measureText(heroStr);

        setTextStyle(true, 11.5f, CYAN);
        canvas.drawText("FPS", 47f + heroW, 28f, textPaint);
        String targetStr = s == null ? "aguardando"
                : String.format(Locale.US, "alvo %d fps", Math.round(s.targetFps > 0 ? s.targetFps : 60f));
        setTextStyle(false, 11.5f, MUTED);
        canvas.drawText(targetStr, 47f + heroW, 44f, textPaint);

        // Right-aligned header pills
        float pillRx = logicalW - 14f;
        if (hdr) {
            float cw = drawPillChipRight(canvas, pillRx, 20f, 24f, "HDR",
                    CHIP_HDR_BG, CHIP_HDR_STROKE, CHIP_HDR_TXT);
            pillRx -= cw + 6f;
        }
        {
            float cw = drawPillChipRight(canvas, pillRx, 20f, 24f, shortCodecName(s),
                    CHIP_CODEC_BG, CHIP_CODEC_STROKE, CHIP_CODEC_TXT);
            pillRx -= cw + 6f;
        }
        String resTag = resolutionTag(s);
        if (!resTag.isEmpty()) {
            drawPillChipRight(canvas, pillRx, 20f, 24f, resTag,
                    CHIP_RES_BG, CHIP_RES_STROKE, CHIP_RES_TXT);
        }

        drawHLine(canvas, 14f, 59f, logicalW - 28f);

        // 4 equal telemetry tiles
        float tileW = 122f;
        float tileH = 58f;
        float tileY = 68f;
        float tileGap = 8f;
        if (cachedTileShader == null) {
            cachedTileShader = new LinearGradient(0f, tileY, 0f, tileY + tileH,
                    TILE_TOP, TILE_BOT, Shader.TileMode.CLAMP);
        }
        for (int i = 0; i < 4; i++) {
            float tx = 14f + i * (tileW + tileGap);
            tileRect.set(tx, tileY, tx + tileW, tileY + tileH);
            fillPaint.setShader(cachedTileShader);
            canvas.drawRoundRect(tileRect, 10f, 10f, fillPaint);
            fillPaint.setShader(null);
            strokePaint.setColor(TILE_RIM);
            strokePaint.setStrokeWidth(1f);
            canvas.drawRoundRect(tileRect, 10f, 10f, strokePaint);
        }

        float totalMs = s != null ? PcCloudOverlay.estimateTotalLatencyMs(s) : 0f;

        // Tile 1: DECODE
        setTextStyle(false, 11f, MUTED);
        canvas.drawText("DECODE", 24f, 84f, textPaint);
        setTextStyle(true, 17f, WHITE);
        canvas.drawText(s == null ? "-- ms" : String.format(Locale.US, "%.2f ms", s.decodeMs), 24f, 105f, textPaint);
        setTextStyle(false, 11f, MUTED);
        String decSub = s == null ? "--"
                : (s.hostLatencyMs >= 0f
                        ? String.format(Locale.US, "host %.1f ms", s.hostLatencyMs)
                        : String.format(Locale.US, "total ~%.0f ms", totalMs));
        canvas.drawText(decSub, 24f, 120f, textPaint);

        // Tile 2: REDE
        setTextStyle(false, 11f, MUTED);
        canvas.drawText("REDE", 154f, 84f, textPaint);
        setTextStyle(true, 17f, WHITE);
        canvas.drawText(s == null ? "-- ms" : String.format(Locale.US, "%d ms", s.rttMs), 154f, 105f, textPaint);
        setTextStyle(false, 11f, MUTED);
        canvas.drawText(s == null ? "--" : String.format(Locale.US, "jitter %d ms", s.rttVarianceMs), 154f, 120f, textPaint);

        // Tile 3: BANDA
        setTextStyle(false, 11f, MUTED);
        canvas.drawText("BANDA", 284f, 84f, textPaint);
        setTextStyle(true, 17f, WHITE);
        canvas.drawText(formatMbps(s), 284f, 105f, textPaint);
        setTextStyle(false, 11f, MUTED);
        canvas.drawText(s == null ? "--" : String.format(Locale.US, "alvo %.0fM", s.targetBitrateMbps), 284f, 120f, textPaint);

        // Tile 4: PERDA
        setTextStyle(false, 11f, MUTED);
        canvas.drawText("PERDA", 414f, 84f, textPaint);
        boolean dropWarn = s != null && s.lossPct > 0.5f;
        setTextStyle(true, 17f, s == null ? MUTED : (dropWarn ? BAD_COL : OK_COL));
        canvas.drawText(s == null ? "--%" : String.format(Locale.US, "%.1f%%", s.lossPct), 414f, 105f, textPaint);
        int stutters = controller != null ? controller.getStuttersLastMinute() : (s != null ? s.stutters : 0);
        setTextStyle(false, 11f, MUTED);
        canvas.drawText(stutters + " stutters/m", 414f, 120f, textPaint);

        // Smooth frametime area graph
        drawFrametimeAreaGraph(canvas, 14f, 134f, logicalW - 28f, 66f, s, totalMs);

        // Optional compact footer (Wi-Fi / Ethernet + Battery/Thermal)
        if (controller != null && hasFooterInfo()) {
            String net = controller.getNetText();
            if (net != null && !net.isEmpty()) {
                setTextStyle(false, 11f, statusColor(controller.getNetStatus()));
                canvas.drawText(net, 16f, 217f, textPaint);
            }
            String dev = controller.getDeviceText();
            if (dev != null && !dev.isEmpty()) {
                setTextStyle(false, 11f, statusColor(controller.getDeviceStatus()));
                textPaint.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(dev, logicalW - 16f, 217f, textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            }
        }
    }

    private void drawFrametimeAreaGraph(Canvas canvas, float gx, float gy, float gw, float gh,
                                        PcCloudStats s, float totalMs) {
        graphRect.set(gx, gy, gx + gw, gy + gh);
        fillPaint.setShader(null);
        fillPaint.setColor(GRAPH_BG);
        canvas.drawRoundRect(graphRect, 10f, 10f, fillPaint);

        strokePaint.setColor(GRAPH_RIM);
        strokePaint.setStrokeWidth(1f);
        canvas.drawRoundRect(graphRect, 10f, 10f, strokePaint);

        setTextStyle(false, 10.5f, MUTED);
        canvas.drawText("FRAMETIME · 30 s", gx + 10f, gy + 15f, textPaint);

        if (s != null) {
            int totalCol = statusColor(grade(totalMs, 25f, 45f));
            setTextStyle(true, 10.5f, totalCol);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(String.format(Locale.US, "total ~%.0f ms", totalMs), gx + gw - 10f, gy + 15f, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        float plotLeft = gx + 8f;
        float plotRight = gx + gw - 8f;
        float plotTop = gy + 22f;
        float plotBottom = gy + gh - 6f;
        float plotW = plotRight - plotLeft;
        float plotH = plotBottom - plotTop;

        float targetFps = (s != null && s.targetFps > 0f) ? s.targetFps : 60f;
        float targetMs = 1000f / Math.max(30f, targetFps);
        float maxRangeMs = 66f;
        float targetNorm = Math.min(1f, targetMs / maxRangeMs);
        float refY = plotBottom - targetNorm * plotH;
        canvas.drawLine(plotLeft, refY, plotRight, refY, dashedPaint);

        if (controller == null) {
            return;
        }
        int count = controller.getGapHistoryCount();
        if (count < 2) {
            return;
        }
        controller.copyGapHistory(gapHistory);
        int startIdx = gapHistory.length - count;

        graphLinePath.reset();
        graphAreaPath.reset();
        float lastX = plotLeft;
        float lastY = plotBottom;

        for (int i = 0; i < count; i++) {
            float gapMs = Math.max(0f, gapHistory[startIdx + i]);
            float norm = Math.min(1f, gapMs / maxRangeMs);
            float px = plotLeft + (float) i / (count - 1) * plotW;
            float py = plotBottom - norm * plotH;
            if (i == 0) {
                graphLinePath.moveTo(px, py);
                graphAreaPath.moveTo(px, plotBottom);
                graphAreaPath.lineTo(px, py);
            } else {
                graphLinePath.lineTo(px, py);
                graphAreaPath.lineTo(px, py);
            }
            lastX = px;
            lastY = py;
        }
        graphAreaPath.lineTo(lastX, plotBottom);
        graphAreaPath.close();

        int curveCol = s != null ? statusColor(overallStatus(s)) : CYAN;
        int rgb = curveCol & 0x00FFFFFF;
        if (cachedGraphShader == null || cachedGraphColor != curveCol
                || Math.abs(cachedGraphTop - plotTop) > 0.5f
                || Math.abs(cachedGraphBottom - plotBottom) > 0.5f) {
            cachedGraphShader = new LinearGradient(0f, plotTop, 0f, plotBottom,
                    rgb | 0x5A000000, rgb | 0x05000000, Shader.TileMode.CLAMP);
            cachedGraphColor = curveCol;
            cachedGraphTop = plotTop;
            cachedGraphBottom = plotBottom;
        }

        graphFillPaint.setShader(cachedGraphShader);
        canvas.drawPath(graphAreaPath, graphFillPaint);

        graphLinePaint.setColor(curveCol);
        canvas.drawPath(graphLinePath, graphLinePaint);

        drawGlowDot(canvas, lastX, lastY, 2.6f, curveCol);
    }
}
