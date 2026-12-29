package com.limelight.binding.video;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.limelight.preferences.PreferenceConfiguration;

import java.util.Locale;

/**
 * PC Cloud: watches a streaming session and, when it ends, suggests a better bitrate.
 *
 * The stream alone can't measure the network's true capacity, so the advice is conservative:
 * - lots of packet loss or stutters -> suggest about 20% less;
 * - a clean session where the encoder actually used (almost) the whole budget for a while ->
 *   suggest about 25% more, so the next session can find out whether the network keeps up.
 * The suggestion is shown the next time the game list is opened, and is only applied if the
 * user accepts it.
 */
public class PcCloudBitrateAdvisor {
    public static final String PREF_ENABLED = "pccloud_bitrate_advisor_enabled";
    private static final String PREF_SUGGESTED_KBPS = "pccloud_bitrate_suggested_kbps";
    private static final String PREF_CURRENT_KBPS = "pccloud_bitrate_current_kbps";
    private static final String PREF_REASON = "pccloud_bitrate_reason";

    private static final int MIN_SAMPLES = 120; // 2 minutes of streaming
    private static final int MIN_KBPS = 10_000;
    private static final int MAX_KBPS = 150_000;

    private int samples;
    private double lossSum;
    private int stutters;
    private int secondsNearBudget;
    private float targetMbps;

    /** Called about once per second with the latest stats. */
    public void record(PcCloudStats s) {
        if (s.targetBitrateMbps <= 0) {
            return;
        }
        samples++;
        lossSum += s.lossPct;
        stutters += s.stutters;
        targetMbps = s.targetBitrateMbps;
        if (s.bitrateMbps >= s.targetBitrateMbps * 0.9f) {
            secondsNearBudget++;
        }
    }

    /** Called when the session ends; stores a suggestion if there is one worth making. */
    public void finishSession(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (!prefs.getBoolean(PREF_ENABLED, true)) {
            return;
        }
        if (samples < MIN_SAMPLES || targetMbps <= 0) {
            return;
        }
        float avgLoss = (float) (lossSum / samples);
        float stuttersPerMin = stutters * 60f / samples;
        int currentKbps = Math.round(targetMbps * 1000);

        int suggestedKbps;
        String reason;
        if (avgLoss > 1f || stuttersPerMin > 6f) {
            suggestedKbps = roundTo5Mbps(currentKbps * 0.8f);
            reason = String.format(Locale.US,
                    "Na última sessão houve %.1f%% de perda e %.0f engasgos por minuto.", avgLoss, stuttersPerMin);
        } else if (avgLoss < 0.2f && stuttersPerMin < 1f && secondsNearBudget >= samples * 0.1f) {
            suggestedKbps = roundTo5Mbps(currentKbps * 1.25f);
            reason = String.format(Locale.US,
                    "A última sessão foi limpa (%.2f%% de perda) e o vídeo usou todo o bitrate em %d s.",
                    avgLoss, secondsNearBudget);
        } else {
            return;
        }

        suggestedKbps = Math.max(MIN_KBPS, Math.min(MAX_KBPS, suggestedKbps));
        if (Math.abs(suggestedKbps - currentKbps) < 5000) {
            return;
        }

        prefs.edit()
                .putInt(PREF_SUGGESTED_KBPS, suggestedKbps)
                .putInt(PREF_CURRENT_KBPS, currentKbps)
                .putString(PREF_REASON, reason)
                .apply();
    }

    /** Shows a pending suggestion (if any) and clears it whatever the answer. */
    public static void maybeShowSuggestion(Activity activity) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        if (!prefs.getBoolean(PREF_ENABLED, true)) {
            prefs.edit().remove(PREF_SUGGESTED_KBPS).remove(PREF_CURRENT_KBPS).remove(PREF_REASON).apply();
            return;
        }
        int suggested = prefs.getInt(PREF_SUGGESTED_KBPS, 0);
        if (suggested <= 0 || activity.isFinishing()) {
            return;
        }
        int current = prefs.getInt(PREF_CURRENT_KBPS, 0);
        String reason = prefs.getString(PREF_REASON, "");
        prefs.edit().remove(PREF_SUGGESTED_KBPS).remove(PREF_CURRENT_KBPS).remove(PREF_REASON).apply();

        String title = suggested > current ? "Sua rede aguenta mais" : "Sua rede está no limite";
        String message = String.format(Locale.US, "%s\n\nSugestão: mudar o bitrate de %d para %d Mbps.",
                reason, current / 1000, suggested / 1000);

        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Aplicar", (d, w) -> PreferenceConfiguration.setBitrateKbps(activity, suggested))
                .setNegativeButton("Agora não", null)
                .setNeutralButton("Não mostrar novamente", (d, w) -> {
                    prefs.edit().putBoolean(PREF_ENABLED, false).apply();
                    android.widget.Toast.makeText(activity,
                            "Sugestões de qualidade desativadas (reative em Configurações)",
                            android.widget.Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private static int roundTo5Mbps(float kbps) {
        return Math.round(kbps / 5000f) * 5000;
    }
}
