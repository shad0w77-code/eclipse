package com.limelight.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.limelight.binding.input.KeyboardTranslator;

import java.util.ArrayList;
import java.util.List;

/**
 * Eclipse modern translucent glass virtual keyboard (6 rows × 77 keys, matching Eclipse PS5).
 * Supports both direct touch (phones/tablets) and D-pad / controller navigation (Android TV / Fire Stick).
 */
public class EclipseKeyboardView extends View {
    public interface Listener {
        void onSendKeys(short[] keys);
        void onClose();
        void onToggleL3R3();
    }

    private static final int MOD_SHIFT = 1;
    private static final int MOD_CTRL = 2;
    private static final int MOD_ALT = 4;

    private static final int ACTION_KEY = 0;
    private static final int ACTION_SHIFT = 1;
    private static final int ACTION_CTRL = 2;
    private static final int ACTION_ALT = 3;
    private static final int ACTION_SPACE = 4;
    private static final int ACTION_BACKSPACE = 5;
    private static final int ACTION_ENTER = 6;
    private static final int ACTION_ALT_F4 = 7;
    private static final int ACTION_CLOSE = 8;

    private static final int STYLE_ALPHA = 0;
    private static final int STYLE_FUNC = 1;
    private static final int STYLE_MOD = 2;
    private static final int STYLE_PRIMARY = 3;
    private static final int STYLE_DANGER = 4;

    // Obsidian + Cyan + Amber palette (matches Eclipse PS5 & EclipseOverlayView)
    private static final int COL_PANEL_BG = 0xE60A101D;
    private static final int COL_PANEL_BORDER = 0x6622D3EE;
    private static final int COL_HEADER_TEXT = 0xFF67E8F9;
    private static final int COL_HINT_TEXT = 0xFF94A3B8;

    private static final int COL_ALPHA_BG = 0xD8121B2E;
    private static final int COL_ALPHA_BORDER = 0x5532466B;
    private static final int COL_ALPHA_TEXT = 0xFFF1EFE8;

    private static final int COL_FUNC_BG = 0xD817233B;
    private static final int COL_FUNC_BORDER = 0x5522D3EE;
    private static final int COL_FUNC_TEXT = 0xFFBAE6FD;

    private static final int COL_MOD_BG = 0xD81B2A44;
    private static final int COL_MOD_BORDER = 0x5564748B;
    private static final int COL_MOD_TEXT = 0xFFE2E8F0;
    private static final int COL_MOD_ON_BG = 0x55F59E0B;
    private static final int COL_MOD_ON_BORDER = 0xFFF59E0B;
    private static final int COL_MOD_ON_TEXT = 0xFFFCD34D;

    private static final int COL_PRIMARY_BG = 0x4422D3EE;
    private static final int COL_PRIMARY_BORDER = 0xFF22D3EE;
    private static final int COL_PRIMARY_TEXT = 0xFFF8FAFC;

    private static final int COL_DANGER_BG = 0x44EF4444;
    private static final int COL_DANGER_BORDER = 0x99F87171;
    private static final int COL_DANGER_TEXT = 0xFFFECACA;

    private static final int COL_FOCUS_GLOW = 0x4422D3EE;
    private static final int COL_FOCUS_BORDER = 0xFF22D3EE;

    private static final class KeySpec {
        final String normal;
        final String shifted;
        final short vk;
        final int action;
        final int widthUnits;
        final int style;

        KeySpec(String normal, String shifted, int vk, int action, int widthUnits, int style) {
            this.normal = normal;
            this.shifted = shifted;
            this.vk = (short) vk;
            this.action = action;
            this.widthUnits = widthUnits;
            this.style = style;
        }
    }

    private static final int ROW_COUNT = 6;
    private static final int ROW_UNITS = 145;
    private static final int[] ROW_OFFSETS = {0, 14, 28, 42, 55, 69, 77};
    private static final KeySpec[] KEYS = {
            // Row 0: Function row (14 keys, sum = 145)
            new KeySpec("ESC", "ESC", 0x1b, ACTION_KEY, 11, STYLE_DANGER),
            new KeySpec("F1", "F1", 0x70, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F2", "F2", 0x71, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F3", "F3", 0x72, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F4", "F4", 0x73, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F5", "F5", 0x74, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F6", "F6", 0x75, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F7", "F7", 0x76, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F8", "F8", 0x77, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F9", "F9", 0x78, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F10", "F10", 0x79, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F11", "F11", 0x7a, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("F12", "F12", 0x7b, ACTION_KEY, 10, STYLE_FUNC),
            new KeySpec("DEL", "DEL", 0x2e, ACTION_KEY, 14, STYLE_FUNC),

            // Row 1: Numbers row (14 keys, sum = 145)
            new KeySpec("`", "~", 0xc0, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("1", "!", 0x31, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("2", "@", 0x32, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("3", "#", 0x33, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("4", "$", 0x34, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("5", "%", 0x35, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("6", "^", 0x36, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("7", "&", 0x37, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("8", "*", 0x38, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("9", "(", 0x39, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("0", ")", 0x30, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("-", "_", 0xbd, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("=", "+", 0xbb, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("BACK", "BACK", 0x08, ACTION_BACKSPACE, 15, STYLE_FUNC),

            // Row 2: QWERTY row (14 keys, sum = 145)
            new KeySpec("TAB", "TAB", 0x09, ACTION_KEY, 15, STYLE_FUNC),
            new KeySpec("q", "Q", 0x51, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("w", "W", 0x57, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("e", "E", 0x45, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("r", "R", 0x52, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("t", "T", 0x54, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("y", "Y", 0x59, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("u", "U", 0x55, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("i", "I", 0x49, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("o", "O", 0x4f, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("p", "P", 0x50, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("[", "{", 0xdb, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("]", "}", 0xdd, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("\\", "|", 0xdc, ACTION_KEY, 10, STYLE_ALPHA),

            // Row 3: ASDF row (13 keys, sum = 145)
            new KeySpec("SHIFT", "SHIFT", 0, ACTION_SHIFT, 18, STYLE_MOD),
            new KeySpec("a", "A", 0x41, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("s", "S", 0x53, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("d", "D", 0x44, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("f", "F", 0x46, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("g", "G", 0x47, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("h", "H", 0x48, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("j", "J", 0x4a, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("k", "K", 0x4b, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("l", "L", 0x4c, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec(";", ":", 0xba, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("'", "\"", 0xde, ACTION_KEY, 10, STYLE_ALPHA),
            new KeySpec("ENTER", "ENTER", 0x0d, ACTION_ENTER, 17, STYLE_PRIMARY),

            // Row 4: ZXCV row (14 keys, sum = 145)
            new KeySpec("CTRL", "CTRL", 0, ACTION_CTRL, 14, STYLE_MOD),
            new KeySpec("z", "Z", 0x5a, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("x", "X", 0x58, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("c", "C", 0x43, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("v", "V", 0x56, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("b", "B", 0x42, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("n", "N", 0x4e, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("m", "M", 0x4d, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec(",", "<", 0xbc, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec(".", ">", 0xbe, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("/", "?", 0xbf, ACTION_KEY, 9, STYLE_ALPHA),
            new KeySpec("UP", "UP", 0x26, ACTION_KEY, 11, STYLE_FUNC),
            new KeySpec("HOME", "HOME", 0x24, ACTION_KEY, 15, STYLE_FUNC),
            new KeySpec("END", "END", 0x23, ACTION_KEY, 15, STYLE_FUNC),

            // Row 5: Bottom row (8 keys, sum = 145)
            new KeySpec("ALT", "ALT", 0, ACTION_ALT, 14, STYLE_MOD),
            new KeySpec("WIN", "WIN", 0x5b, ACTION_KEY, 14, STYLE_FUNC),
            new KeySpec("SPACE", "SPACE", 0x20, ACTION_SPACE, 48, STYLE_ALPHA),
            new KeySpec("ALT+F4", "ALT+F4", 0, ACTION_ALT_F4, 16, STYLE_DANGER),
            new KeySpec("LT", "LT", 0x25, ACTION_KEY, 11, STYLE_FUNC),
            new KeySpec("DN", "DN", 0x28, ACTION_KEY, 11, STYLE_FUNC),
            new KeySpec("RT", "RT", 0x27, ACTION_KEY, 11, STYLE_FUNC),
            new KeySpec("FECHAR", "FECHAR", 0, ACTION_CLOSE, 20, STYLE_DANGER),
    };

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panelRect = new RectF();
    private final RectF[] keyRects = new RectF[KEYS.length];
    private final RectF tmpRect = new RectF();

    private Listener listener;
    private int selectedIndex = 29; // 'q' initially
    private int pressedIndex = -1;
    private int modMask = 0;
    private boolean l3r3Shown = false;
    private final RectF l3r3PillRect = new RectF();
    private float density = 1f;

    public EclipseKeyboardView(Context context) {
        super(context);
        init(context);
    }

    public EclipseKeyboardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public EclipseKeyboardView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        strokePaint.setStyle(Paint.Style.STROKE);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < KEYS.length; i++) {
            keyRects[i] = new RectF();
        }
        setClickable(true);
        setFocusable(false);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setL3R3Shown(boolean shown) {
        if (this.l3r3Shown != shown) {
            this.l3r3Shown = shown;
            invalidate();
        }
    }

    public void resetModifiers() {
        modMask = 0;
        pressedIndex = -1;
        invalidate();
    }

    public void moveSelection(int dRow, int dCol) {
        int curRow = rowOf(selectedIndex);
        int curStart = ROW_OFFSETS[curRow];
        int curEnd = ROW_OFFSETS[curRow + 1];

        if (dCol != 0) {
            int count = curEnd - curStart;
            int offset = selectedIndex - curStart;
            offset = (offset + dCol + count) % count;
            selectedIndex = curStart + offset;
            invalidate();
            return;
        }
        if (dRow != 0) {
            int targetRow = (curRow + dRow + ROW_COUNT) % ROW_COUNT;
            float cx = keyRects[selectedIndex].centerX();
            int bestIdx = ROW_OFFSETS[targetRow];
            float bestDist = Float.MAX_VALUE;
            for (int i = ROW_OFFSETS[targetRow]; i < ROW_OFFSETS[targetRow + 1]; i++) {
                float d = Math.abs(keyRects[i].centerX() - cx);
                if (d < bestDist) {
                    bestDist = d;
                    bestIdx = i;
                }
            }
            selectedIndex = bestIdx;
            invalidate();
        }
    }

    public void pressSelected() {
        if (selectedIndex >= 0 && selectedIndex < KEYS.length) {
            triggerKey(KEYS[selectedIndex]);
        }
    }

    public void pressBackspace() {
        sendCombo((short) KeyboardTranslator.VK_BACK_SPACE);
    }

    public void toggleShift() {
        modMask ^= MOD_SHIFT;
        invalidate();
    }

    private int rowOf(int index) {
        for (int r = 0; r < ROW_COUNT; r++) {
            if (index >= ROW_OFFSETS[r] && index < ROW_OFFSETS[r + 1]) {
                return r;
            }
        }
        return 0;
    }

    private void triggerKey(KeySpec key) {
        switch (key.action) {
            case ACTION_SHIFT:
                modMask ^= MOD_SHIFT;
                invalidate();
                break;
            case ACTION_CTRL:
                modMask ^= MOD_CTRL;
                invalidate();
                break;
            case ACTION_ALT:
                modMask ^= MOD_ALT;
                invalidate();
                break;
            case ACTION_ALT_F4:
                modMask = 0;
                if (listener != null) {
                    listener.onSendKeys(new short[]{(short) KeyboardTranslator.VK_LMENU, (short) KeyboardTranslator.VK_F4});
                }
                invalidate();
                break;
            case ACTION_CLOSE:
                modMask = 0;
                if (listener != null) {
                    listener.onClose();
                }
                invalidate();
                break;
            case ACTION_BACKSPACE:
            case ACTION_ENTER:
            case ACTION_SPACE:
            case ACTION_KEY:
            default:
                sendCombo(key.vk);
                break;
        }
    }

    private void sendCombo(short vk) {
        List<Short> seq = new ArrayList<>(4);
        if ((modMask & MOD_CTRL) != 0) seq.add((short) KeyboardTranslator.VK_LCONTROL);
        if ((modMask & MOD_ALT) != 0) seq.add((short) KeyboardTranslator.VK_LMENU);
        if ((modMask & MOD_SHIFT) != 0) seq.add((short) KeyboardTranslator.VK_LSHIFT);
        seq.add(vk);

        short[] out = new short[seq.size()];
        for (int i = 0; i < seq.size(); i++) {
            out[i] = seq.get(i);
        }
        modMask = 0;
        invalidate();
        if (listener != null) {
            listener.onSendKeys(out);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeLayout(w, h);
    }

    private void computeLayout(int w, int h) {
        if (w <= 0 || h <= 0) return;

        float marginBottom = dp(10);
        float panelW = Math.min(w * 0.94f, dp(920));
        float panelH = Math.min(h * 0.56f, dp(320));
        float left = (w - panelW) / 2f;
        float bottom = h - marginBottom;
        float top = bottom - panelH;
        panelRect.set(left, top, left + panelW, bottom);

        float padX = dp(10);
        float headerH = dp(28);
        float padBottom = dp(9);
        float gap = dp(4);

        float gridW = panelW - padX * 2f;
        float gridH = panelH - headerH - padBottom;
        float rowH = (gridH - gap * (ROW_COUNT - 1)) / ROW_COUNT;

        for (int r = 0; r < ROW_COUNT; r++) {
            int start = ROW_OFFSETS[r];
            int end = ROW_OFFSETS[r + 1];
            int count = end - start;
            float availW = gridW - gap * (count - 1);
            float y = top + headerH + r * (rowH + gap);
            float x = left + padX;
            for (int i = start; i < end; i++) {
                float kw = availW * (KEYS[i].widthUnits / (float) ROW_UNITS);
                keyRects[i].set(x, y, x + kw, y + rowH);
                x += kw + gap;
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0 || getHeight() == 0) return;
        if (panelRect.isEmpty()) computeLayout(getWidth(), getHeight());

        float panelRadius = dp(14);
        // Translucent obsidian glass panel
        fillPaint.setColor(COL_PANEL_BG);
        canvas.drawRoundRect(panelRect, panelRadius, panelRadius, fillPaint);
        strokePaint.setColor(COL_PANEL_BORDER);
        strokePaint.setStrokeWidth(dp(1.25f));
        canvas.drawRoundRect(panelRect, panelRadius, panelRadius, strokePaint);

        // Header bar
        float headerY = panelRect.top + dp(18);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(COL_HEADER_TEXT);
        textPaint.setTextSize(dp(10.5f));
        canvas.drawText("TECLADO ECLIPSE", panelRect.left + dp(12), headerY, textPaint);

        // Active modifier pills (Amber)
        float pillX = panelRect.left + dp(128);
        pillX = drawModPill(canvas, "SHIFT", (modMask & MOD_SHIFT) != 0, pillX, panelRect.top + dp(7));
        pillX = drawModPill(canvas, "CTRL", (modMask & MOD_CTRL) != 0, pillX, panelRect.top + dp(7));
        drawModPill(canvas, "ALT", (modMask & MOD_ALT) != 0, pillX, panelRect.top + dp(7));

        // Right hint + clickable L3/R3 toggle pill
        textPaint.setTextSize(dp(8.8f));
        String l3r3Label = l3r3Shown ? "L3·R3: ON" : "L3·R3: OFF";
        float pillW = textPaint.measureText(l3r3Label) + dp(14);
        float pillH = dp(17);
        float pillTop = panelRect.top + dp(5.5f);
        float pillRight = panelRect.right - dp(12);
        l3r3PillRect.set(pillRight - pillW, pillTop, pillRight, pillTop + pillH);
        fillPaint.setColor(l3r3Shown ? COL_MOD_ON_BG : COL_FUNC_BG);
        canvas.drawRoundRect(l3r3PillRect, dp(7), dp(7), fillPaint);
        strokePaint.setColor(l3r3Shown ? COL_MOD_ON_BORDER : COL_FUNC_BORDER);
        strokePaint.setStrokeWidth(dp(1f));
        canvas.drawRoundRect(l3r3PillRect, dp(7), dp(7), strokePaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(l3r3Shown ? COL_MOD_ON_TEXT : COL_FUNC_TEXT);
        Paint.FontMetrics lfm = textPaint.getFontMetrics();
        canvas.drawText(l3r3Label, l3r3PillRect.centerX(), l3r3PillRect.centerY() - (lfm.ascent + lfm.descent) / 2f, textPaint);

        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setColor(COL_HINT_TEXT);
        textPaint.setTextSize(dp(9.5f));
        canvas.drawText("Toque ou D-pad · A enviar · B fechar", l3r3PillRect.left - dp(10), headerY, textPaint);

        // Draw all 77 keys
        textPaint.setTextAlign(Paint.Align.CENTER);
        boolean shifted = (modMask & MOD_SHIFT) != 0;
        float keyRadius = dp(6);

        for (int i = 0; i < KEYS.length; i++) {
            KeySpec k = KEYS[i];
            RectF rect = keyRects[i];
            boolean focused = (i == selectedIndex) || (i == pressedIndex);
            boolean modActive = (k.action == ACTION_SHIFT && (modMask & MOD_SHIFT) != 0)
                    || (k.action == ACTION_CTRL && (modMask & MOD_CTRL) != 0)
                    || (k.action == ACTION_ALT && (modMask & MOD_ALT) != 0);

            int bg, border, fg;
            if (modActive) {
                bg = COL_MOD_ON_BG;
                border = COL_MOD_ON_BORDER;
                fg = COL_MOD_ON_TEXT;
            } else {
                switch (k.style) {
                    case STYLE_FUNC:
                        bg = COL_FUNC_BG;
                        border = COL_FUNC_BORDER;
                        fg = COL_FUNC_TEXT;
                        break;
                    case STYLE_MOD:
                        bg = COL_MOD_BG;
                        border = COL_MOD_BORDER;
                        fg = COL_MOD_TEXT;
                        break;
                    case STYLE_PRIMARY:
                        bg = COL_PRIMARY_BG;
                        border = COL_PRIMARY_BORDER;
                        fg = COL_PRIMARY_TEXT;
                        break;
                    case STYLE_DANGER:
                        bg = COL_DANGER_BG;
                        border = COL_DANGER_BORDER;
                        fg = COL_DANGER_TEXT;
                        break;
                    case STYLE_ALPHA:
                    default:
                        bg = COL_ALPHA_BG;
                        border = COL_ALPHA_BORDER;
                        fg = COL_ALPHA_TEXT;
                        break;
                }
            }

            if (focused) {
                tmpRect.set(rect.left - dp(1.5f), rect.top - dp(1.5f), rect.right + dp(1.5f), rect.bottom + dp(1.5f));
                fillPaint.setColor(COL_FOCUS_GLOW);
                canvas.drawRoundRect(tmpRect, keyRadius + dp(1.5f), keyRadius + dp(1.5f), fillPaint);
            }

            fillPaint.setColor(bg);
            canvas.drawRoundRect(rect, keyRadius, keyRadius, fillPaint);

            strokePaint.setColor(focused ? COL_FOCUS_BORDER : border);
            strokePaint.setStrokeWidth(focused ? dp(2f) : dp(1f));
            canvas.drawRoundRect(rect, keyRadius, keyRadius, strokePaint);

            String label = shifted ? k.shifted : k.normal;
            float baseText = Math.min(rect.height() * 0.42f, label.length() >= 5 ? dp(9.5f) : (label.length() >= 3 ? dp(10.5f) : dp(12.5f)));
            textPaint.setTextSize(baseText);
            textPaint.setColor(fg);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textY = rect.centerY() - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(label, rect.centerX(), textY, textPaint);
        }
    }

    private float drawModPill(Canvas canvas, String label, boolean active, float x, float top) {
        if (!active) return x;
        float h = dp(15);
        textPaint.setTextSize(dp(8.5f));
        float w = textPaint.measureText(label) + dp(12);
        tmpRect.set(x, top, x + w, top + h);
        fillPaint.setColor(COL_MOD_ON_BG);
        canvas.drawRoundRect(tmpRect, dp(6), dp(6), fillPaint);
        strokePaint.setColor(COL_MOD_ON_BORDER);
        strokePaint.setStrokeWidth(dp(1f));
        canvas.drawRoundRect(tmpRect, dp(6), dp(6), strokePaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(COL_MOD_ON_TEXT);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
        return x + w + dp(5);
    }

    private int hitTest(float x, float y) {
        for (int i = 0; i < KEYS.length; i++) {
            if (keyRects[i].contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getVisibility() != VISIBLE) return false;
        float x = event.getX();
        float y = event.getY();
        int idx = hitTest(x, y);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (panelRect.contains(x, y)) {
                    if (l3r3PillRect.contains(x, y)) {
                        if (listener != null) {
                            listener.onToggleL3R3();
                        }
                        return true;
                    }
                    if (idx >= 0) {
                        selectedIndex = idx;
                        pressedIndex = idx;
                        invalidate();
                    }
                    return true;
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (pressedIndex != idx && panelRect.contains(x, y)) {
                    pressedIndex = idx;
                    if (idx >= 0) selectedIndex = idx;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressedIndex >= 0 && idx == pressedIndex) {
                    KeySpec key = KEYS[idx];
                    pressedIndex = -1;
                    triggerKey(key);
                } else {
                    pressedIndex = -1;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedIndex = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private float dp(float v) {
        return v * density;
    }
}
