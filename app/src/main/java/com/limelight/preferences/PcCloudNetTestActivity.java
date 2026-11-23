package com.limelight.preferences;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.List;
import java.util.Locale;

/**
 * PC Cloud "Streaming test": a speedometer on the left while PcCloudNetTest bursts real UDP
 * traffic from the PC Cloud Helper, a friendly checklist on the right, then a recommendation
 * card with Apply. Landscape, one screen, no scrolling; works with touch, remote or controller.
 */
public class PcCloudNetTestActivity extends Activity {
    private static final int BG = 0xFF0B1220, SURFACE = 0xFF121B2E, SURFACE2 = 0xFF1B2A44, ACCENT = 0xFF22D3EE;
    private static final int ACCENT_DARK = 0xFF0891B2, TEXT = 0xFFF1EFE8, MUTED = 0xFF888780, SOFT = 0xFFB4B2A9;
    private static final int GREEN = 0xFF97C459, GREEN_BG = 0xFF1C3324, RED = 0xFFF09595, RED_BG = 0xFF3A1E24;

    private static final int PENDING = 0, RUNNING = 1, DONE = 2, FAILED = 3;

    private GaugeView gauge;
    private TextView phase, verdict, recText;
    private ProgressBar progress;
    private Stage deviceStage, latencyStage, speedStage;
    private TextView[] speedChips;
    private LinearLayout resultCard;
    private TextView apply, close;

    private final PcCloudNetTest test = new PcCloudNetTest();
    private WifiManager.WifiLock wifiLock;
    private int recW, recH, recFps, recKbps;
    private float bestMbps;

    // PC Cloud: full screen like a game; re-apply when the window regains focus
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            com.limelight.ui.PcCloudTvHome.enterImmersive(this);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        buildUi();

        String host = findHost();
        if (host == null) {
            phase.setText("Nenhum PC encontrado");
            showMessage("Adicione o seu PC no PC Cloud primeiro.");
            return;
        }

        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            wifiLock = wm.createWifiLock(mode, "PC Cloud streaming test");
            wifiLock.acquire();
        }

        deviceStage.set(RUNNING, "Verificando tela e decodificador…");
        phase.setText("Preparando o teste");
        new Thread(() -> runTest(host)).start();
    }

    private void runTest(String host) {
        PcCloudDeviceTest.Result device = PcCloudDeviceTest.run(this);
        recW = device.width;
        recH = device.height;
        recFps = device.fps;
        ui(() -> {
            deviceStage.set(DONE, resName(device.width, device.height) + " · " + device.fps + " fps");
            latencyStage.set(RUNNING, "Medindo…");
            phase.setText("Medindo a latência até o PC");
            setTestProgress(10);
        });

        final int steps = PcCloudNetTest.STEPS_KBPS.length;
        PcCloudNetTest.Result net;
        try {
            net = test.run(host, new PcCloudNetTest.Listener() {
                @Override
                public void onLatency(float avgMs, float jitterMs) {
                    android.util.Log.i("PcCloudNetTest", String.format(Locale.US, "latency %.1f ms jitter %.1f ms", avgMs, jitterMs));
                    ui(() -> {
                        latencyStage.set(DONE, String.format(Locale.US, "%.0f ms · %s", avgMs, latencyWord(avgMs, jitterMs)));
                        speedStage.set(RUNNING, "Enviando vídeo de teste do PC");
                        setTestProgress(20);
                    });
                }

                @Override
                public void onStepStart(int index, int kbps) {
                    ui(() -> {
                        phase.setText(String.format(Locale.US, "Testando %d Mbps", kbps / 1000));
                        chip(index, RUNNING);
                        setTestProgress(20 + 80 * index / steps);
                    });
                }

                @Override
                public void onProgress(float mbps) {
                    ui(() -> gauge.animateTo(mbps));
                }

                @Override
                public void onStepDone(int index, PcCloudNetTest.StepResult r) {
                    android.util.Log.i("PcCloudNetTest", String.format(Locale.US,
                            "step %d target=%d kbps achieved=%.1f Mbps loss=%.2f%% maxGap=%d ms passed=%b",
                            index, r.targetKbps, r.achievedMbps, r.lossPct, r.maxGapMs, r.passed));
                    ui(() -> {
                        chip(index, r.passed ? DONE : FAILED);
                        if (r.passed) bestMbps = Math.max(bestMbps, r.achievedMbps);
                        setTestProgress(20 + 80 * (index + 1) / steps);
                    });
                }
            });
        } catch (Exception e) {
            net = new PcCloudNetTest.Result();
        }

        final PcCloudNetTest.Result fnet = net;
        ui(() -> showResult(device, fnet));
    }

    private void showResult(PcCloudDeviceTest.Result device, PcCloudNetTest.Result net) {
        releaseWifiLock();
        setTestProgress(100);
        for (int i = 0; i < speedChips.length; i++) {
            if (speedChips[i].getTag() == null || (int) speedChips[i].getTag() == PENDING
                    || (int) speedChips[i].getTag() == RUNNING) {
                speedChips[i].setAlpha(0.35f);
            }
        }

        if (!net.helperFound) {
            gauge.animateTo(0);
            gauge.setCaption("sem resposta");
            phase.setText("O PC não respondeu");
            latencyStage.set(FAILED, "Sem resposta do PC");
            speedStage.set(FAILED, "Não foi possível medir");
            recKbps = device.bitrateKbps;
            verdict.setText("Confira se o PC está ligado, na mesma rede e com o PC Cloud Helper instalado. Pelo aparelho, o ideal é:");
        } else {
            // The stream adds error correction and bursts, so keep ~20% headroom over what passed
            int netKbps = net.bestPassedKbps > 0 ? Math.round(net.bestPassedKbps * 0.8f) : 10_000;
            recKbps = Math.max(10_000, Math.min(150_000, Math.round(netKbps / 5000f) * 5000));
            if (net.bestPassedKbps == 0) {
                // Network can't even hold the first step: favour a lighter mode
                recW = Math.min(device.width, 1280);
                recH = Math.min(device.height, 720);
                recFps = Math.min(device.fps, 60);
            }
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                    .putInt(PcCloudSettingsActivity.K_LAST_TEST_KBPS, recKbps)
                    .putLong(PcCloudSettingsActivity.K_LAST_TEST_TIME, System.currentTimeMillis())
                    .apply();

            gauge.animateTo(bestMbps);
            gauge.setCaption("Mbps estáveis");
            phase.setText("Teste concluído");
            int best = net.bestPassedKbps / 1000;
            if (best >= 120) {
                speedStage.set(DONE, "Aguenta " + best + " Mbps sem perdas");
                verdict.setText("Rede excelente para jogar. Recomendado:");
            } else if (best > 0) {
                speedStage.set(DONE, "Aguenta até " + best + " Mbps");
                verdict.setText("Rede boa, com limite. Recomendado:");
            } else {
                speedStage.set(FAILED, "Instável já em 20 Mbps");
                verdict.setText("Rede fraca: aproxime do roteador ou use 5 GHz. Recomendado:");
            }
        }

        recText.setText(resName(recW, recH) + " · " + recFps + " fps · " + recKbps / 1000 + " Mbps");
        resultCard.setVisibility(View.VISIBLE);
        apply.setVisibility(View.VISIBLE);
        close.setText("Agora não");
        apply.requestFocus();
    }

    private void showMessage(String text) {
        verdict.setText(text);
        recText.setVisibility(View.GONE);
        resultCard.setVisibility(View.VISIBLE);
        apply.setVisibility(View.GONE);
        close.setText("Fechar");
        close.requestFocus();
    }

    private void applyRecommendation() {
        PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString(PreferenceConfiguration.RESOLUTION_PREF_STRING, recW + "x" + recH)
                .putString(PreferenceConfiguration.FPS_PREF_STRING, Integer.toString(recFps))
                .putInt(PreferenceConfiguration.BITRATE_PREF_STRING, recKbps)
                .putString(PreferenceConfiguration.PCCLOUD_PRESET_PREF_STRING, "custom")
                .apply();
        setResult(RESULT_OK);
        finish();
    }

    private static String latencyWord(float ms, float jitter) {
        if (ms < 15 && jitter < 10) return "ótima";
        if (ms < 30) return "boa";
        if (ms < 60) return "aceitável";
        return "alta";
    }

    private static String resName(int w, int h) {
        if (w == 3840 && h == 2160) return "4K";
        if ((w == 2560 && h == 1440) || (w == 1920 && h == 1080) || (w == 1280 && h == 720)) return h + "p";
        return w + "×" + h;
    }

    private String findHost() {
        String extra = getIntent().getStringExtra("host");
        if (extra != null) return extra;
        ComputerDatabaseManager db = new ComputerDatabaseManager(this);
        try {
            List<ComputerDetails> all = db.getAllComputers();
            for (ComputerDetails c : all) {
                ComputerDetails.AddressTuple a = c.localAddress != null ? c.localAddress
                        : c.manualAddress != null ? c.manualAddress : c.activeAddress;
                if (a != null && a.address != null) return a.address;
            }
        } finally {
            db.close();
        }
        return null;
    }

    private void ui(Runnable r) {
        runOnUiThread(() -> {
            if (!isFinishing()) r.run();
        });
    }

    private void releaseWifiLock() {
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
    }

    @Override
    protected void onDestroy() {
        test.cancel();
        releaseWifiLock();
        super.onDestroy();
    }

    // ---- UI ----

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private void setTestProgress(int pct) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            progress.setProgress(pct, true);
        } else {
            progress.setProgress(pct);
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(BG);
        final int pl = dp(32), pt = dp(18), pr = dp(32), pb = dp(18);
        root.setPadding(pl, pt, pr, pb);
        // Keep clear of a camera cutout (system bars are hidden)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets c = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            v.setPadding(pl + c.left, pt + c.top, pr + c.right, pb + c.bottom);
            return insets;
        });

        // Left: speedometer, phase and progress
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        gauge = new GaugeView(this);
        left.addView(gauge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        phase = text("", 16, TEXT, true);
        phase.setGravity(Gravity.CENTER);
        left.addView(phase, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(ACCENT));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(SURFACE2));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(220), dp(8));
        pp.topMargin = dp(8);
        left.addView(progress, pp);
        root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // Right: title, checklist, result
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.addView(text("Teste de streaming", 22, TEXT, true));
        TextView sub = text("Mede o quanto a sua rede aguenta sem travar o jogo.", 13, MUTED, false);
        sub.setPadding(0, dp(2), 0, dp(10));
        right.addView(sub);

        deviceStage = new Stage("1", "Aparelho");
        latencyStage = new Stage("2", "Latência");
        speedStage = new Stage("3", "Velocidade");
        right.addView(deviceStage.view);
        right.addView(latencyStage.view);
        right.addView(speedStage.view);

        LinearLayout chips = new LinearLayout(this);
        chips.setPadding(dp(38), 0, 0, dp(6));
        int n = PcCloudNetTest.STEPS_KBPS.length;
        speedChips = new TextView[n];
        for (int i = 0; i < n; i++) {
            TextView c = text(String.valueOf(PcCloudNetTest.STEPS_KBPS[i] / 1000), 12, MUTED, true);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(8), dp(3), dp(8), dp(3));
            c.setBackground(rounded(SURFACE, 10, 0, 0));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cp.leftMargin = dp(6);
            chips.addView(c, cp);
            speedChips[i] = c;
        }
        right.addView(chips);

        View spacer = new View(this);
        right.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        resultCard = new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setBackground(rounded(SURFACE, 14, 0, 0));
        resultCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        resultCard.setVisibility(View.INVISIBLE);
        verdict = text("", 13, SOFT, false);
        resultCard.addView(verdict);
        recText = text("", 20, ACCENT, true);
        recText.setPadding(0, dp(4), 0, dp(10));
        resultCard.addView(recText);
        LinearLayout buttons = new LinearLayout(this);
        apply = button("Aplicar", true);
        apply.setOnClickListener(v -> applyRecommendation());
        close = button("Agora não", false);
        close.setOnClickListener(v -> finish());
        buttons.addView(apply);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.leftMargin = dp(10);
        buttons.addView(close, bp);
        resultCard.addView(buttons);
        right.addView(resultCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rp.leftMargin = dp(28);
        root.addView(right, rp);

        for (TextView c : speedChips) c.setTag(PENDING);
        setContentView(root);
    }

    private TextView button(String label, boolean primary) {
        TextView b = text(label, 15, primary ? BG : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(22), dp(9), dp(22), dp(9));
        int fill = primary ? ACCENT : SURFACE2;
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, rounded(fill, 22, primary ? Color.WHITE : ACCENT, 3));
        s.addState(new int[]{android.R.attr.state_pressed}, rounded(primary ? ACCENT_DARK : SURFACE, 22, 0, 0));
        s.addState(new int[]{}, rounded(fill, 22, 0, 0));
        b.setBackground(s);
        b.setFocusable(true);
        b.setClickable(true);
        return b;
    }

    private void chip(int index, int state) {
        if (index < 0 || index >= speedChips.length) return;
        TextView c = speedChips[index];
        c.setTag(state);
        c.setAlpha(1f);
        switch (state) {
            case RUNNING:
                c.setTextColor(ACCENT);
                c.setBackground(rounded(SURFACE, 10, ACCENT, 2));
                break;
            case DONE:
                c.setTextColor(GREEN);
                c.setBackground(rounded(GREEN_BG, 10, 0, 0));
                break;
            case FAILED:
                c.setTextColor(RED);
                c.setBackground(rounded(RED_BG, 10, 0, 0));
                break;
            default:
                c.setTextColor(MUTED);
                c.setBackground(rounded(SURFACE, 10, 0, 0));
        }
    }

    /** One line of the checklist: numbered circle, title and a short friendly value. */
    private class Stage {
        final LinearLayout view;
        final TextView icon, value;
        private final String number;

        Stage(String number, String title) {
            this.number = number;
            view = new LinearLayout(PcCloudNetTestActivity.this);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(0, dp(5), 0, dp(5));
            icon = text(number, 13, MUTED, true);
            icon.setGravity(Gravity.CENTER);
            view.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));
            LinearLayout col = new LinearLayout(PcCloudNetTestActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), 0, 0, 0);
            col.addView(text(title, 15, TEXT, true));
            value = text("Aguardando", 13, MUTED, false);
            col.addView(value);
            view.addView(col);
            set(PENDING, "Aguardando");
        }

        void set(int state, String v) {
            value.setText(v);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            switch (state) {
                case RUNNING:
                    g.setColor(SURFACE);
                    g.setStroke(dp(2), ACCENT);
                    icon.setText(number);
                    icon.setTextColor(ACCENT);
                    value.setTextColor(ACCENT);
                    break;
                case DONE:
                    g.setColor(GREEN_BG);
                    icon.setText("✓");
                    icon.setTextColor(GREEN);
                    value.setTextColor(SOFT);
                    break;
                case FAILED:
                    g.setColor(RED_BG);
                    icon.setText("✕");
                    icon.setTextColor(RED);
                    value.setTextColor(RED);
                    break;
                default:
                    g.setColor(SURFACE);
                    icon.setText(number);
                    icon.setTextColor(MUTED);
                    value.setTextColor(MUTED);
            }
            icon.setBackground(g);
        }
    }

    /** Speedometer: 240° gradient arc from 0 to 200 Mbps with ticks, eased needle, value in the middle. */
    private static class GaugeView extends View {
        private static final float MAX = 200f;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private final float d;
        private float value;
        private String caption = "Mbps";
        private ValueAnimator anim;

        GaugeView(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
            track.setColor(SURFACE2);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeCap(Paint.Cap.ROUND);
            needle.setColor(TEXT);
            needle.setStrokeCap(Paint.Cap.ROUND);
            big.setColor(TEXT);
            big.setTextAlign(Paint.Align.CENTER);
            big.setTypeface(Typeface.DEFAULT_BOLD);
            small.setColor(MUTED);
            small.setTextAlign(Paint.Align.CENTER);
            tick.setColor(MUTED);
            tick.setTextAlign(Paint.Align.CENTER);
        }

        void setCaption(String c) {
            caption = c;
            invalidate();
        }

        void animateTo(float target) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(value, Math.max(0, Math.min(MAX, target)));
            anim.setDuration(350);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                value = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            // The 240° arc spans 1.5 r vertically (r above the centre, r*sin(30°) below)
            float stroke = Math.max(10 * d, Math.min(w, h) * 0.06f);
            float r = Math.min(w / 2f - stroke, (h - stroke * 2) / 1.5f);
            float cx = w / 2f, cy = stroke + r + (h - stroke * 2 - r * 1.5f) / 2f;
            track.setStrokeWidth(stroke);
            fill.setStrokeWidth(stroke);
            needle.setStrokeWidth(Math.max(3 * d, stroke * 0.25f));
            arc.set(cx - r, cy - r, cx + r, cy + r);

            canvas.drawArc(arc, 150, 240, false, track);
            float sweep = 240 * (value / MAX);
            if (sweep > 0.5f) {
                SweepGradient g = new SweepGradient(cx, cy, new int[]{ACCENT_DARK, ACCENT, ACCENT_DARK},
                        new float[]{0f, 0.5f, 1f});
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setRotate(90, cx, cy);
                g.setLocalMatrix(m);
                fill.setShader(g);
                canvas.drawArc(arc, 150, sweep, false, fill);
            }

            // Scale labels inside the arc
            tick.setTextSize(Math.max(10 * d, r * 0.09f));
            for (int v = 0; v <= 200; v += 50) {
                double a = Math.toRadians(150 + 240 * v / MAX);
                float tr = r - stroke * 1.6f;
                canvas.drawText(String.valueOf(v), cx + (float) Math.cos(a) * tr,
                        cy + (float) Math.sin(a) * tr + tick.getTextSize() / 3f, tick);
            }

            // Knob riding on the arc (no centre needle, so it never covers the number)
            double ang = Math.toRadians(150 + sweep);
            canvas.drawCircle(cx + (float) (Math.cos(ang) * (r)), cy + (float) (Math.sin(ang) * (r)), stroke * 0.42f, needle);

            big.setTextSize(r * 0.42f);
            small.setTextSize(Math.max(12 * d, r * 0.11f));
            canvas.drawText(String.format(Locale.US, "%.0f", value), cx, cy + r * 0.30f, big);
            canvas.drawText(caption, cx, cy + r * 0.30f + small.getTextSize() * 1.5f, small);
        }
    }
}
