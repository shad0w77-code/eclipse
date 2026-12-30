package com.limelight.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.preference.PreferenceManager;
import android.text.Html;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.binding.video.PcCloudOverlay;
import com.limelight.preferences.PcCloudNetTestActivity;
import com.limelight.preferences.PcCloudSettingsActivity;
import com.limelight.preferences.PreferenceConfiguration;

/**
 * PC Cloud: the TV home extras around the game row - network status, the "quick settings"
 * cards (quality, overlay, latency, network test) and the controller hints footer.
 */
public class PcCloudTvHome {
    private static final int TEXT = 0xFFF1EFE8, MUTED = 0xFF888780, ACCENT = 0xFF22D3EE;
    private static final String K_OVERLAY = "checkbox_enable_perf_overlay", K_OVERLAY_LEVEL = "pccloud_overlay_level",
            K_OVERLAY_SCALE = "pccloud_overlay_scale";
    private static final String K_LATENCY = "pccloud_latency_mode", K_LAST_TEST_KBPS = "pccloud_last_test_kbps";

    /** What the touchable button hints do (same as the controller buttons). */
    public interface Actions {
        void confirm();
        void back();
        void options();
    }

    private final Activity activity;
    private final SharedPreferences prefs;
    private TextView qualityValue, overlayValue, latencyValue, testValue;

    public PcCloudTvHome(Activity activity) {
        this.activity = activity;
        this.prefs = PreferenceManager.getDefaultSharedPreferences(activity);
    }

    /** PC Cloud: full screen like a game - no status or navigation bar (swipe shows them briefly). */
    public static void enterImmersive(Activity a) {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(a.getWindow(), false);
        androidx.core.view.WindowInsetsControllerCompat c =
                androidx.core.view.WindowCompat.getInsetsController(a.getWindow(), a.getWindow().getDecorView());
        c.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
    }

    public void bind(Actions actions) {
        LinearLayout row = activity.findViewById(R.id.tvQuickRow);
        row.removeAllViews();
        qualityValue = addCard(row, "Qualidade", v -> openSettings());
        overlayValue = addCard(row, "Overlay", v -> cycleOverlay());
        latencyValue = addCard(row, "Latência", v -> toggleLatency());
        testValue = addCard(row, "Testar rede", v ->
                activity.startActivity(new Intent(activity, PcCloudNetTestActivity.class)));

        LinearLayout hints = activity.findViewById(R.id.tvHints);
        hints.removeAllViews();
        addHint(hints, "A", "Confirmar", v -> actions.confirm());
        addHint(hints, "B", "Voltar", v -> actions.back());
        addHint(hints, "Y", "Opções", v -> actions.options());
        addHint(hints, "Start", "Configurações", v -> openSettings());
        refresh();
    }

    // Touchable on phones; not focusable so the remote/controller focus stays on the content
    private void addHint(LinearLayout parent, String key, String label, View.OnClickListener click) {
        TextView chip = new TextView(activity);
        chip.setText(Html.fromHtml("<font color='#22D3EE'><b>" + key + "</b></font> " + label));
        chip.setTextColor(0xFFB4B2A9);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF121B2E);
        bg.setCornerRadius(dp(16));
        chip.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x5522D3EE), bg, null));
        chip.setFocusable(false);
        chip.setClickable(true);
        chip.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) {
            lp.leftMargin = dp(10);
        }
        parent.addView(chip, lp);
    }

    public void refresh() {
        PreferenceConfiguration cfg = PreferenceConfiguration.readPreferences(activity);
        qualityValue.setText(resName(cfg.width, cfg.height) + " · " + Math.round(cfg.fps) + " fps · "
                + Math.round(cfg.bitrate / 1000f) + " Mbps");

        boolean on = prefs.getBoolean(K_OVERLAY, false);
        int scale = prefs.getInt(K_OVERLAY_SCALE, EclipseOverlayView.DEFAULT_SCALE_PERCENT);
        String overlayLabel = PcCloudOverlay.levelName(prefs.getInt(K_OVERLAY_LEVEL, 2));
        if (on && scale != 100) {
            overlayLabel += " · " + scale + "%";
        }
        overlayValue.setText(on ? overlayLabel : "Desligado");

        latencyValue.setText("responsive".equals(prefs.getString(K_LATENCY, "balanced")) ? "Responsivo" : "Equilibrado");

        int tested = prefs.getInt(K_LAST_TEST_KBPS, 0);
        testValue.setText(tested > 0 ? "Recomendado: " + Math.round(tested / 1000f) + " Mbps" : "Ainda não testada");

        TextView net = activity.findViewById(R.id.tvNetText);
        net.setText(networkSummary());
    }

    public void openSettings() {
        activity.startActivity(new Intent(activity, PcCloudSettingsActivity.class));
    }

    private void cycleOverlay() {
        boolean on = prefs.getBoolean(K_OVERLAY, false);
        int level = prefs.getInt(K_OVERLAY_LEVEL, 2);
        SharedPreferences.Editor e = prefs.edit();
        if (!on) {
            e.putBoolean(K_OVERLAY, true).putInt(K_OVERLAY_LEVEL, PcCloudOverlay.LEVEL_MINIMAL);
        } else if (level >= PcCloudOverlay.LEVEL_DETAILED) {
            e.putBoolean(K_OVERLAY, false);
        } else {
            e.putInt(K_OVERLAY_LEVEL, level + 1);
        }
        e.apply();
        refresh();
    }

    private void toggleLatency() {
        boolean responsive = "responsive".equals(prefs.getString(K_LATENCY, "balanced"));
        prefs.edit().putString(K_LATENCY, responsive ? "balanced" : "responsive").apply();
        refresh();
    }

    private TextView addCard(LinearLayout row, String title, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.pccloud_tv_card_bg);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(click);
        card.setOnFocusChangeListener((v, has) ->
                v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(120).start());

        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        card.addView(t);

        TextView value = new TextView(activity);
        value.setTextColor(ACCENT);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        value.setPadding(0, dp(4), 0, 0);
        card.addView(value);

        LinearLayout.LayoutParams lp;
        if (row.getOrientation() == LinearLayout.VERTICAL) {
            // Phone: cards stacked in the right column
            card.setPadding(dp(14), dp(6), dp(14), dp(6));
            lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
            if (row.getChildCount() > 0) {
                lp.topMargin = dp(8);
            }
        } else {
            lp = new LinearLayout.LayoutParams(0, dp(74), 1f);
            if (row.getChildCount() > 0) {
                lp.leftMargin = dp(14);
            }
        }
        row.addView(card, lp);
        return value;
    }

    private static String resName(int w, int h) {
        if (w == 3840 && h == 2160) return "4K";
        if (w == 2560 && h == 1440) return "1440p";
        if (w == 1920 && h == 1080) return "1080p";
        if (w == 1280 && h == 720) return "720p";
        return w + "×" + h;
    }

    @SuppressWarnings("deprecation")
    private String networkSummary() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ConnectivityManager cm = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network a = cm != null ? cm.getActiveNetwork() : null;
                NetworkCapabilities nc = a != null ? cm.getNetworkCapabilities(a) : null;
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    return "Cabo de rede";
                }
            }
            WifiManager wm = (WifiManager) activity.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo wi = wm != null ? wm.getConnectionInfo() : null;
            if (wi != null && wi.getLinkSpeed() > 0) {
                int f = wi.getFrequency(), rssi = wi.getRssi();
                String band = f >= 5925 ? "6 GHz" : f >= 4900 ? "5 GHz" : "2,4 GHz";
                String q = rssi >= -60 ? "excelente" : rssi >= -67 ? "bom" : rssi >= -75 ? "fraco" : "muito fraco";
                return "Wi-Fi " + band + " · sinal " + q;
            }
        } catch (RuntimeException ignored) {
        }
        return "";
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
