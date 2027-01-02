package com.limelight.preferences;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.preference.PreferenceManager;

import com.limelight.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PC Cloud settings home: one screen with what matters (quality, picture, overlay, controller,
 * audio), chips / segmented buttons / switches instead of long checkbox descriptions. Everything
 * else lives in "Advanced", which opens the classic settings screen with only the extra options.
 *
 * Writes the same SharedPreferences keys the rest of the app reads.
 */
public class PcCloudSettingsActivity extends AppCompatActivity {
    private static final int BG = 0xFF0B1220, CARD = 0xFF121B2E, CHIP = 0xFF1B2A44, LINE = 0xFF1F2B45;
    private static final int ACCENT = 0xFF22D3EE, TEXT = 0xFFF1EFE8, MUTED = 0xFF888780, SOFT = 0xFFB4B2A9;

    // Keys shared with PreferenceConfiguration / Game
    private static final String K_RES = "list_resolution", K_FPS = "list_fps", K_BITRATE = "seekbar_bitrate_kbps";
    private static final String K_VDISPLAY = "checkbox_use_virtual_display";
    private static final String K_EXTRA_RES = "pccloud_extra_native_resolutions";
    private static final String K_OVERLAY = "checkbox_enable_perf_overlay", K_OVERLAY_LEVEL = "pccloud_overlay_level",
            K_OVERLAY_SCALE = "pccloud_overlay_scale";
    private static final String K_RUMBLE = "checkbox_enable_rumble", K_FLIP = "checkbox_flip_face_buttons";
    private static final String K_AUDIO = "list_audio_config", K_HOST_AUDIO = "checkbox_host_audio";
    private static final String K_PRESET = "pccloud_preset";
    static final String K_LAST_TEST_KBPS = "pccloud_last_test_kbps", K_LAST_TEST_TIME = "pccloud_last_test_time";

    private static final int REQ_TEST = 1;

    private SharedPreferences prefs;
    private LinearLayout content;
    private ScrollView scroll;
    private int[] nativeMode;
    private List<int[]> nativeModes;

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
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        nativeModes = PreferenceConfiguration.getNativeResolutions(this);
        if (!nativeModes.isEmpty()) {
            nativeMode = nativeModes.get(0);
        } else {
            nativeMode = new int[]{1920, 1080, 60};
            nativeModes = new ArrayList<>();
            nativeModes.add(nativeMode);
        }

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(20), dp(16), dp(24));
        scroll.addView(content);
        setContentView(scroll);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
    }

    @Override
    protected void onResume() {
        super.onResume();
        com.limelight.utils.EclipseUpdater.resumePendingInstall(this);
        render(); // values may have changed in Advanced or in the streaming test
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        render();
    }

    // ---------------------------------------------------------------- screen

    private void render() {
        int scrollY = scroll.getScrollY();
        content.removeAllViews();

        TextView title = text("Configurações", 24, TEXT, true);
        title.setPadding(dp(4), 0, 0, dp(14));
        content.addView(title);

        content.addView(heroCard());

        header("IMAGEM");
        LinearLayout picture = card();
        picture.addView(label("Resolução"));
        picture.addView(resolutionChips());
        picture.addView(switchRow("Resoluções intermediárias (720p até nativa)", K_EXTRA_RES, false, true, this::render));
        picture.addView(label("FPS"));
        picture.addView(fpsSegments());
        picture.addView(bitrateSlider());
        picture.addView(label("Latência"));
        picture.addView(latencySegments());
        picture.addView(switchRow("Tela virtual no PC", K_VDISPLAY, true, true));
        picture.addView(switchRow("Sugestões de qualidade ao desconectar",
                com.limelight.binding.video.PcCloudBitrateAdvisor.PREF_ENABLED, true, false));
        content.addView(picture);

        header("OVERLAY DE DESEMPENHO");
        LinearLayout overlay = card();
        overlay.addView(overlaySegments());
        overlay.addView(label("Tamanho do overlay"));
        overlay.addView(overlayScaleSegments());
        TextView hint = text("No jogo: Select + R3 overlay · Select + L3 Alt+F4 · Select + Y teclado", 12, MUTED, false);
        hint.setPadding(dp(2), dp(6), 0, dp(10));
        overlay.addView(hint);
        content.addView(overlay);

        header("CONTROLE E ÁUDIO");
        LinearLayout ctl = card();
        ctl.addView(switchRow("Vibração do controle", K_RUMBLE, true, true));
        ctl.addView(switchRow("Inverter A/B e X/Y", K_FLIP, false, true));
        ctl.addView(audioRow());
        ctl.addView(switchRow("Som também no PC", K_HOST_AUDIO, false, false));
        content.addView(ctl);

        header("CONTROLE VIRTUAL (TOQUE)");
        LinearLayout vpad = card();
        vpad.addView(switchRow("Controle virtual na tela", "checkbox_show_onscreen_controls", false, true));
        vpad.addView(switchRow("Ocultar ao conectar controle físico", "checkbox_hide_osc_when_has_gamepad", true, true));
        vpad.addView(switchRow("Mostrar botões L3 e R3",
                com.limelight.ui.EclipseVirtualControllerView.PREF_SHOW_L3R3, false, true));
        vpad.addView(switchRow("Vibração tátil", "checkbox_vibrate_osc", true, true));
        vpad.addView(label("Opacidade"));
        vpad.addView(vpadOpacitySegments());
        vpad.addView(label("Tamanho"));
        vpad.addView(vpadScaleSegments());
        vpad.addView(label("Estilo dos botões"));
        vpad.addView(vpadStyleSegments());
        content.addView(vpad);

        LinearLayout more = card();
        more.addView(switchRow("Abrir direto no PC (quando só há um)", com.limelight.PcView.PREF_OPEN_SINGLE_PC, true, true));
        more.addView(switchRow("Verificar atualizações ao abrir",
                com.limelight.utils.EclipseUpdater.PREF_AUTO_CHECK, true, true));
        more.addView(navRow("Verificar atualizações", "v" + com.limelight.BuildConfig.VERSION_NAME,
                v -> com.limelight.utils.EclipseUpdater.checkForUpdates(this, true), true));
        more.addView(navRow("Avançado", "Mais opções", v -> {
            Intent i = new Intent(this, StreamSettings.class);
            i.putExtra(StreamSettings.EXTRA_ADVANCED_ONLY, true);
            startActivity(i);
        }, true));
        more.addView(navRow("Sobre o Eclipse", "", v -> showAbout(), false));
        LinearLayout.LayoutParams mp = (LinearLayout.LayoutParams) more.getLayoutParams();
        mp.topMargin = dp(16);
        content.addView(more);

        scroll.post(() -> scroll.scrollTo(0, scrollY));
    }

    private View heroCard() {
        LinearLayout hero = card();
        hero.setPadding(dp(16), dp(16), dp(16), dp(16));

        String res = prefs.getString(K_RES, nativeMode[0] + "x" + nativeMode[1]).replace("x", "×");
        String fps = prefs.getString(K_FPS, "60");
        int kbps = currentBitrate();
        hero.addView(text(String.format(Locale.US, "%s · %s fps · %d Mbps", res, fps, kbps / 1000), 20, TEXT, true));

        TextView sub = text(networkSummary(), 12, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(12));
        hero.addView(sub);

        String preset = prefs.getString(K_PRESET, "custom");
        LinearLayout chips = flow();
        String[][] presets = {{"auto", "Auto"}, {"max", "Máxima"}, {"balanced", "Equilíbrio"}, {"saver", "Economia"}};
        for (String[] p : presets) {
            chips.addView(chip(p[1], p[0].equals(preset), v -> {
                if (PreferenceConfiguration.applyQualityPreset(this, p[0])) {
                    prefs.edit().putString(K_PRESET, p[0]).apply();
                }
                render();
            }));
        }
        if ("custom".equals(preset)) {
            // Shows that the values were tuned by hand (or by the test); not clickable
            TextView custom = chip("Personalizado", true, null);
            custom.setFocusable(false);
            custom.setClickable(false);
            chips.addView(custom);
        }
        hero.addView(chips);

        TextView test = text("  Testar rede", 13, BG, true);
        test.setCompoundDrawablePadding(dp(6));
        test.setPadding(dp(16), dp(9), dp(16), dp(9));
        test.setBackground(rounded(ACCENT, dp(20)));
        focusable(test);
        test.setOnClickListener(v -> startActivityForResult(new Intent(this, PcCloudNetTestActivity.class), REQ_TEST));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(10);
        hero.addView(test, tp);
        return hero;
    }

    private static boolean hasResolution(List<int[]> modes, int w, int h) {
        for (int[] m : modes) {
            if (m[0] == w && m[1] == h) return true;
        }
        return false;
    }

    private View resolutionChips() {
        String current = prefs.getString(K_RES, nativeMode[0] + "x" + nativeMode[1]);
        boolean showExtra = prefs.getBoolean(K_EXTRA_RES, false);
        List<int[]> displayNative = showExtra
                ? PreferenceConfiguration.buildResolutionsWithIntermediates(nativeModes)
                : nativeModes;
        boolean multiNative = displayNative.size() > 1;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        List<String[]> nativeOptions = new ArrayList<>();
        boolean known = false;
        for (int[] m : displayNative) {
            String value = m[0] + "x" + m[1];
            String display = m[0] + "×" + m[1];
            nativeOptions.add(new String[]{value, multiNative ? display : "Nativa " + display});
            known |= value.equals(current);
        }

        List<String[]> stdOptions = new ArrayList<>();
        int[][] std = {{2560, 1440}, {1920, 1080}, {1280, 720}};
        String[] names = {"1440p", "1080p", "720p"};
        for (int i = 0; i < std.length; i++) {
            // Compare by width: phones are wider than 16:9, so 2560x1440 still fits a 3088x1440 screen
            if (std[i][0] < nativeMode[0] && !hasResolution(displayNative, std[i][0], std[i][1])) {
                String value = std[i][0] + "x" + std[i][1];
                stdOptions.add(new String[]{value, names[i]});
                known |= value.equals(current);
            }
        }
        if (!known) {
            stdOptions.add(new String[]{current, current.replace("x", "×")});
        }

        if (multiNative) {
            TextView nativeSub = text("Tela do aparelho (sem tarjas)", 11, MUTED, false);
            nativeSub.setPadding(dp(2), dp(2), 0, dp(4));
            box.addView(nativeSub);
            LinearLayout nativeRow = flow();
            for (String[] o : nativeOptions) {
                nativeRow.addView(chip(o[1], o[0].equals(current), v -> {
                    prefs.edit().putString(K_RES, o[0]).putString(K_PRESET, "custom").apply();
                    render();
                }));
            }
            box.addView(nativeRow);

            if (!stdOptions.isEmpty()) {
                TextView stdSub = text("Padrão 16:9", 11, MUTED, false);
                stdSub.setPadding(dp(2), dp(2), 0, dp(4));
                box.addView(stdSub);
                LinearLayout stdRow = flow();
                for (String[] o : stdOptions) {
                    stdRow.addView(chip(o[1], o[0].equals(current), v -> {
                        prefs.edit().putString(K_RES, o[0]).putString(K_PRESET, "custom").apply();
                        render();
                    }));
                }
                box.addView(stdRow);
            }
        } else {
            LinearLayout row = flow();
            for (String[] o : nativeOptions) {
                row.addView(chip(o[1], o[0].equals(current), v -> {
                    prefs.edit().putString(K_RES, o[0]).putString(K_PRESET, "custom").apply();
                    render();
                }));
            }
            for (String[] o : stdOptions) {
                row.addView(chip(o[1], o[0].equals(current), v -> {
                    prefs.edit().putString(K_RES, o[0]).putString(K_PRESET, "custom").apply();
                    render();
                }));
            }
            box.addView(row);
        }
        return box;
    }

    private View fpsSegments() {
        String current = prefs.getString(K_FPS, "60");
        List<String> values = new ArrayList<>();
        for (int f : new int[]{30, 60, 90, 120}) if (f <= nativeMode[2]) values.add(Integer.toString(f));
        if (!values.contains(Integer.toString(nativeMode[2]))) values.add(Integer.toString(nativeMode[2]));
        if (!values.contains(current)) values.add(current);
        String[] labels = values.toArray(new String[0]);
        return segmented(labels, values.indexOf(current), idx -> {
            prefs.edit().putString(K_FPS, labels[idx]).putString(K_PRESET, "custom").apply();
            render();
        });
    }

    private View bitrateSlider() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(10), 0, dp(4));

        LinearLayout top = new LinearLayout(this);
        TextView name = text("Bitrate", 13, SOFT, false);
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = text("", 14, TEXT, true);
        top.addView(value);
        box.addView(top);

        // 5..150 Mbps in 5 Mbps steps
        SeekBar bar = new SeekBar(this);
        bar.setMax(29);
        int mbps = Math.max(5, Math.min(150, Math.round(currentBitrate() / 1000f)));
        bar.setProgress(Math.round((mbps - 5) / 5f));
        value.setText(mbps + " Mbps");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                value.setText((5 + p * 5) + " Mbps");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                saveBitrate(5 + s.getProgress() * 5);
            }
        });
        // D-pad / remote: save after each step too
        bar.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) saveBitrate(5 + bar.getProgress() * 5);
            return false;
        });
        box.addView(bar);

        int tested = prefs.getInt(K_LAST_TEST_KBPS, 0);
        if (tested > 0) {
            TextView rec = text("Recomendado pelo teste: " + tested / 1000 + " Mbps", 11, 0xFF97C459, false);
            rec.setPadding(0, dp(2), 0, 0);
            box.addView(rec);
        }
        return box;
    }

    private void saveBitrate(int mbps) {
        prefs.edit().putInt(K_BITRATE, mbps * 1000).putString(K_PRESET, "custom").apply();
        // Refresh the summary card only (keeps the slider under the finger)
        View hero = content.getChildAt(1);
        if (hero instanceof LinearLayout && ((LinearLayout) hero).getChildCount() > 0
                && ((LinearLayout) hero).getChildAt(0) instanceof TextView) {
            String res = prefs.getString(K_RES, "").replace("x", "×");
            ((TextView) ((LinearLayout) hero).getChildAt(0)).setText(
                    String.format(Locale.US, "%s · %s fps · %d Mbps", res, prefs.getString(K_FPS, "60"), mbps));
        }
    }

    private View latencySegments() {
        String[] values = {"balanced", "responsive"};
        String[] labels = {"Equilibrado", "Responsivo"};
        String[] hints = {
                "Sincroniza com a tela. Mais liso, um pouco mais de atraso.",
                "Mostra o quadro mais novo assim que chega. Menos atraso.",
        };
        String current = PreferenceConfiguration.getLatencyMode(prefs);
        int idx = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) idx = i;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(segmented(labels, idx, i -> {
            prefs.edit().putString(PreferenceConfiguration.PCCLOUD_LATENCY_MODE_PREF_STRING, values[i]).apply();
            render();
        }));
        TextView hint = text(hints[idx], 12, MUTED, false);
        hint.setPadding(dp(2), 0, 0, dp(8));
        box.addView(hint);
        return box;
    }

    private View overlaySegments() {
        boolean on = prefs.getBoolean(K_OVERLAY, false);
        int level = prefs.getInt(K_OVERLAY_LEVEL, 2);
        int selected = on ? Math.max(1, Math.min(3, level)) : 0;
        String[] labels = {"Desligado", "Mínimo", "Compacto", "Detalhado"};
        return segmented(labels, selected, idx -> {
            SharedPreferences.Editor e = prefs.edit().putBoolean(K_OVERLAY, idx > 0);
            if (idx > 0) e.putInt(K_OVERLAY_LEVEL, idx);
            e.apply();
            render();
        });
    }

    private View overlayScaleSegments() {
        int[] presets = com.limelight.ui.EclipseOverlayView.SCALE_PRESETS;
        int current = prefs.getInt(K_OVERLAY_SCALE, com.limelight.ui.EclipseOverlayView.DEFAULT_SCALE_PERCENT);
        String[] labels = new String[presets.length];
        int selected = 2; // 100%
        for (int i = 0; i < presets.length; i++) {
            labels[i] = presets[i] + "%";
            if (presets[i] == current) {
                selected = i;
            }
        }
        return segmented(labels, selected, idx -> {
            prefs.edit().putInt(K_OVERLAY_SCALE, presets[idx]).apply();
            render();
        });
    }

    private View vpadOpacitySegments() {
        int[] presets = com.limelight.ui.EclipseVirtualControllerView.OPACITY_PRESETS;
        int current = prefs.getInt(com.limelight.ui.EclipseVirtualControllerView.PREF_OPACITY,
                com.limelight.ui.EclipseVirtualControllerView.DEFAULT_OPACITY_PERCENT);
        String[] labels = new String[presets.length];
        int selected = 2;
        for (int i = 0; i < presets.length; i++) {
            labels[i] = presets[i] + "%";
            if (presets[i] == current) {
                selected = i;
            }
        }
        return segmented(labels, selected, idx -> {
            prefs.edit().putInt(com.limelight.ui.EclipseVirtualControllerView.PREF_OPACITY, presets[idx]).apply();
            render();
        });
    }

    private View vpadScaleSegments() {
        int[] presets = com.limelight.ui.EclipseVirtualControllerView.SCALE_PRESETS;
        int current = prefs.getInt(com.limelight.ui.EclipseVirtualControllerView.PREF_SCALE,
                com.limelight.ui.EclipseVirtualControllerView.DEFAULT_SCALE_PERCENT);
        String[] labels = new String[presets.length];
        int selected = 2;
        for (int i = 0; i < presets.length; i++) {
            labels[i] = presets[i] + "%";
            if (presets[i] == current) {
                selected = i;
            }
        }
        return segmented(labels, selected, idx -> {
            prefs.edit().putInt(com.limelight.ui.EclipseVirtualControllerView.PREF_SCALE, presets[idx]).apply();
            render();
        });
    }

    private View vpadStyleSegments() {
        String[] values = {
                com.limelight.ui.EclipseVirtualControllerView.STYLE_XBOX,
                com.limelight.ui.EclipseVirtualControllerView.STYLE_PS
        };
        String[] labels = {"Xbox", "PlayStation"};
        String current = prefs.getString(com.limelight.ui.EclipseVirtualControllerView.PREF_STYLE, values[0]);
        int selected = values[1].equals(current) ? 1 : 0;
        return segmented(labels, selected, idx -> {
            prefs.edit().putString(com.limelight.ui.EclipseVirtualControllerView.PREF_STYLE, values[idx]).apply();
            render();
        });
    }

    private View audioRow() {
        String[] values = {"2", "51", "71"};
        String[] names = {"Estéreo", "5.1", "7.1"};
        String cur = prefs.getString(K_AUDIO, "2");
        int idx = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(cur)) idx = i;
        final int selected = idx;
        return navRow("Som", names[idx], v -> new AlertDialog.Builder(this)
                .setTitle("Som")
                .setSingleChoiceItems(names, selected, (d, which) -> {
                    prefs.edit().putString(K_AUDIO, values[which]).apply();
                    d.dismiss();
                    render();
                })
                .show(), true);
    }

    private void showAbout() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        new AlertDialog.Builder(this)
                .setTitle("Eclipse " + version)
                .setMessage(R.string.pccloud_about_summary)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // ---------------------------------------------------------------- data helpers

    private int currentBitrate() {
        int kbps = prefs.getInt(K_BITRATE, 0);
        if (kbps <= 0) {
            kbps = PreferenceConfiguration.getDefaultBitrate(
                    prefs.getString(K_RES, nativeMode[0] + "x" + nativeMode[1]), prefs.getString(K_FPS, "60"));
        }
        return kbps;
    }


    @SuppressWarnings("deprecation")
    private String networkSummary() {
        String net = "Rede desconhecida";
        try {
            boolean ethernet = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                Network a = cm != null ? cm.getActiveNetwork() : null;
                NetworkCapabilities nc = a != null ? cm.getNetworkCapabilities(a) : null;
                ethernet = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            }
            if (ethernet) {
                net = "Cabo de rede";
            } else {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                WifiInfo wi = wm != null ? wm.getConnectionInfo() : null;
                if (wi != null && wi.getLinkSpeed() > 0) {
                    int f = wi.getFrequency(), rssi = wi.getRssi();
                    String band = f >= 5925 ? "6 GHz" : f >= 4900 ? "5 GHz" : "2,4 GHz";
                    String q = rssi >= -60 ? "excelente" : rssi >= -67 ? "bom" : rssi >= -75 ? "fraco" : "muito fraco";
                    net = "Wi-Fi " + band + " · sinal " + q;
                }
            }
        } catch (RuntimeException ignored) {
        }
        long t = prefs.getLong(K_LAST_TEST_TIME, 0);
        if (t > 0) {
            net += " · testado " + DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        }
        return net;
    }

    // ---------------------------------------------------------------- widgets

    private interface IntCallback {
        void on(int value);
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    /** Remote/controller friendly: a visible cyan outline when focused. */
    private void focusable(View v) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnFocusChangeListener((view, has) -> {
            view.setScaleX(has ? 1.05f : 1f);
            view.setScaleY(has ? 1.05f : 1f);
            if (view.getBackground() instanceof GradientDrawable) {
                ((GradientDrawable) view.getBackground()).setStroke(has ? dp(2) : 0, TEXT);
            }
        });
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 13, SOFT, false);
        t.setPadding(dp(2), dp(10), 0, dp(6));
        return t;
    }

    private void header(String s) {
        TextView t = text(s, 11, ACCENT, true);
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(6), dp(18), 0, dp(6));
        content.addView(t);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(6), dp(14), dp(6));
        c.setBackground(rounded(CARD, dp(16)));
        c.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return c;
    }

    private LinearLayout flow() {
        // Simple wrapping row: chips go into horizontal lines of up to 3
        LinearLayout col = new LinearLayout(this) {
            private LinearLayout line;

            @Override
            public void addView(View child) {
                if (line == null || line.getChildCount() >= 3) {
                    line = new LinearLayout(getContext());
                    super.addView(line);
                }
                line.addView(child);
            }
        };
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private TextView chip(String s, boolean on, View.OnClickListener click) {
        TextView c = text(s, 13, on ? BG : SOFT, on);
        c.setPadding(dp(12), dp(7), dp(12), dp(7));
        c.setBackground(rounded(on ? ACCENT : CHIP, dp(16)));
        focusable(c);
        c.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(6), dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private View segmented(String[] labels, int selected, IntCallback onPick) {
        LinearLayout seg = new LinearLayout(this);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg.setBackground(rounded(BG, dp(12)));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView s = text(labels[i], 13, i == selected ? BG : SOFT, i == selected);
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, dp(8), 0, dp(8));
            s.setBackground(rounded(i == selected ? ACCENT : BG, dp(10)));
            focusable(s);
            s.setOnClickListener(v -> onPick.on(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(dp(2), 0, dp(2), 0);
            seg.addView(s, lp);
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMargins(0, dp(2), 0, dp(6));
        seg.setLayoutParams(sp);
        return seg;
    }

    private View switchRow(String title, String key, boolean def, boolean divider) {
        return switchRow(title, key, def, divider, null);
    }

    private View switchRow(String title, String key, boolean def, boolean divider, Runnable onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        TextView t = text(title, 15, TEXT, false);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        SwitchCompat sw = new SwitchCompat(this);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            if (onToggle != null) {
                onToggle.run();
            }
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return withDivider(row, divider);
    }

    private View navRow(String title, String value, View.OnClickListener click, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        row.addView(text(title, 15, TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(text(value + "  ›", 13, MUTED, false));
        row.setBackground(rounded(0x00000000, dp(8)));
        focusable(row);
        row.setOnClickListener(click);
        return withDivider(row, divider);
    }

    private View withDivider(View row, boolean divider) {
        if (!divider) return row;
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row);
        View line = new View(this);
        line.setBackgroundColor(LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f))));
        return wrap;
    }
}
