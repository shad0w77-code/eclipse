package com.limelight.preferences;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.List;
import java.util.Locale;

/**
 * PC Cloud "Streaming test": animated speedometer while PcCloudNetTest bursts real UDP traffic
 * from the PC Cloud Helper, then recommends resolution / fps / bitrate with an Apply button.
 */
public class PcCloudNetTestActivity extends Activity {
    private static final int BG = 0xFF0B1220, SURFACE = 0xFF121B2E, ACCENT = 0xFF22D3EE;
    private static final int TEXT = 0xFFF1EFE8, MUTED = 0xFF888780, GREEN = 0xFF97C459, RED = 0xFFF09595;

    private GaugeView gauge;
    private TextView status, steps, result;
    private Button apply, close;
    private final StringBuilder stepLog = new StringBuilder();
    private final PcCloudNetTest test = new PcCloudNetTest();
    private WifiManager.WifiLock wifiLock;
    private int recW, recH, recFps, recKbps;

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
        buildUi();

        String host = findHost();
        if (host == null) {
            status.setText("Nenhum PC encontrado. Adicione o seu PC no PC Cloud primeiro.");
            close.setVisibility(View.VISIBLE);
            return;
        }

        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            wifiLock = wm.createWifiLock(mode, "PC Cloud streaming test");
            wifiLock.acquire();
        }

        status.setText("Analisando o aparelho…");
        new Thread(() -> runTest(host)).start();
    }

    private void runTest(String host) {
        PcCloudDeviceTest.Result device = PcCloudDeviceTest.run(this);
        recW = device.width;
        recH = device.height;
        recFps = device.fps;
        ui(() -> status.setText("Medindo a latência até o PC…"));

        PcCloudNetTest.Result net;
        try {
            net = test.run(host, new PcCloudNetTest.Listener() {
                @Override
                public void onLatency(float avgMs, float jitterMs) {
                    android.util.Log.i("PcCloudNetTest", String.format(Locale.US, "latency %.1f ms jitter %.1f ms", avgMs, jitterMs));
                    ui(() -> {
                        stepLog.append(String.format(Locale.US, "Latência: %.1f ms (variação %.1f ms)\n", avgMs, jitterMs));
                        steps.setText(stepLog);
                    });
                }

                @Override
                public void onStepStart(int index, int kbps) {
                    ui(() -> status.setText(String.format(Locale.US, "Etapa %d de %d · testando %d Mbps",
                            index + 1, PcCloudNetTest.STEPS_KBPS.length, kbps / 1000)));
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
                        stepLog.append(String.format(Locale.US, "%s %3d Mbps → recebeu %.0f Mbps, perda %.1f%%, pausa máx %d ms\n",
                                r.passed ? "✓" : "✗", r.targetKbps / 1000, r.achievedMbps, r.lossPct, r.maxGapMs));
                        steps.setText(stepLog);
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
        gauge.animateTo(0);
        if (!net.helperFound) {
            status.setText("O PC não respondeu ao teste.");
            result.setText("Instale o PC Cloud Helper no PC (tools\\host\\install-helper.ps1) e confira se o PC está ligado e na mesma rede.\n\nEnquanto isso, a recomendação pelo aparelho é:\n"
                    + String.format(Locale.US, "%dx%d · %d fps · %d Mbps", device.width, device.height, device.fps, device.bitrateKbps / 1000));
            recKbps = device.bitrateKbps;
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
            status.setText("Teste concluído");
            result.setText(String.format(Locale.US, "Recomendado para este aparelho:\n%dx%d · %d fps · %d Mbps",
                    recW, recH, recFps, recKbps / 1000));
        }
        result.setTextColor(ACCENT);
        apply.setVisibility(View.VISIBLE);
        close.setVisibility(View.VISIBLE);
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

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText("Teste de streaming");
        title.setTextColor(TEXT);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        gauge = new GaugeView(this);
        root.addView(gauge, new LinearLayout.LayoutParams(dp(260), dp(200)));

        status = new TextView(this);
        status.setTextColor(TEXT);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        steps = new TextView(this);
        steps.setTextColor(MUTED);
        steps.setTextSize(12);
        steps.setTypeface(Typeface.MONOSPACE);
        steps.setPadding(dp(12), dp(12), dp(12), dp(12));
        steps.setBackgroundColor(SURFACE);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(14);
        root.addView(steps, sp);

        result = new TextView(this);
        result.setTextColor(TEXT);
        result.setTextSize(16);
        result.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(14);
        root.addView(result, rp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        apply = new Button(this);
        apply.setText("Aplicar");
        apply.setVisibility(View.GONE);
        apply.setOnClickListener(v -> applyRecommendation());
        close = new Button(this);
        close.setText("Fechar");
        close.setVisibility(View.GONE);
        close.setOnClickListener(v -> finish());
        buttons.addView(apply);
        buttons.addView(close);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(12);
        root.addView(buttons, bp);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
    }

    /** Speedometer: 240° arc from 0 to 200 Mbps, with an eased needle. */
    private static class GaugeView extends View {
        private static final float MAX = 200f;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private float value;
        private ValueAnimator anim;

        GaugeView(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(14 * d);
            track.setStrokeCap(Paint.Cap.ROUND);
            track.setColor(SURFACE);
            fill.set(track);
            fill.setColor(ACCENT);
            needle.setColor(TEXT);
            needle.setStrokeWidth(3 * d);
            needle.setStrokeCap(Paint.Cap.ROUND);
            big.setColor(TEXT);
            big.setTextAlign(Paint.Align.CENTER);
            big.setTextSize(40 * d);
            big.setTypeface(Typeface.DEFAULT_BOLD);
            small.setColor(MUTED);
            small.setTextAlign(Paint.Align.CENTER);
            small.setTextSize(14 * d);
        }

        void animateTo(float target) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(value, Math.max(0, Math.min(MAX, target)));
            anim.setDuration(250);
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
            float pad = track.getStrokeWidth();
            float r = Math.min(w / 2f, h * 0.62f) - pad;
            float cx = w / 2f, cy = h * 0.62f;
            arc.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawArc(arc, 150, 240, false, track);
            float sweep = 240 * (value / MAX);
            if (sweep > 0.5f) canvas.drawArc(arc, 150, sweep, false, fill);

            double ang = Math.toRadians(150 + sweep);
            float nl = r * 0.78f;
            canvas.drawLine(cx, cy, cx + (float) (Math.cos(ang) * nl), cy + (float) (Math.sin(ang) * nl), needle);
            canvas.drawCircle(cx, cy, needle.getStrokeWidth() * 2, needle);

            canvas.drawText(String.format(Locale.US, "%.0f", value), cx, cy + r * 0.55f, big);
            canvas.drawText("Mbps", cx, cy + r * 0.55f + small.getTextSize() * 1.3f, small);
        }
    }
}
