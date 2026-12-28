package com.limelight.binding.video;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.Locale;

/**
 * Formats {@link PcCloudStats} into the three PC Cloud overlay levels:
 * 1 = minimal, 2 = compact single line, 3 = detailed panel with a 30 s frame-pacing graph.
 * Keeps short histories (graph and stutters per minute) across updates.
 */
public class PcCloudOverlay {
    public static final int LEVEL_MINIMAL = 1;
    public static final int LEVEL_COMPACT = 2;
    public static final int LEVEL_DETAILED = 3;

    private static final int GREEN = 0xFF97C459;
    private static final int AMBER = 0xFFEF9F27;
    private static final int RED = 0xFFF09595;
    private static final int LABEL = 0xFFB4B2A9;
    private static final int TEXT = 0xFFF1EFE8;

    public static final int STATUS_OK = 0;
    public static final int STATUS_WARN = 1;
    public static final int STATUS_BAD = 2;

    private static final int OK = STATUS_OK, WARN = STATUS_WARN, BAD = STATUS_BAD;

    private static final int GRAPH_SECONDS = 30;
    private static final int STUTTER_WINDOW_SECONDS = 60;
    private static final char[] BARS = {'▁', '▂', '▃', '▄', '▅', '▆', '▇', '█'};

    private final Context context;
    private final float[] frameGapHistoryMs = new float[GRAPH_SECONDS];
    private int gapHistoryCount;
    private final int[] stutterHistory = new int[STUTTER_WINDOW_SECONDS];
    private int stutterHistoryIndex;

    // Device info is cheap but there's no need to read it more than every few seconds
    private long lastDeviceReadMs;
    private String netText = "";
    private int netStatus = OK;
    private String deviceText = "";
    private int deviceStatus = OK;

    public PcCloudOverlay(Context context) {
        this.context = context.getApplicationContext();
    }

    public static int nextLevel(int level) {
        return level >= LEVEL_DETAILED ? LEVEL_MINIMAL : level + 1;
    }

    public static String levelName(int level) {
        switch (level) {
            case LEVEL_MINIMAL: return "Mínimo";
            case LEVEL_COMPACT: return "Compacto";
            case LEVEL_DETAILED: return "Detalhado";
            default: return "Desligado";
        }
    }

    /** Must be called on the UI thread. */
    public CharSequence render(PcCloudStats s, int level) {
        recordHistory(s);
        readDeviceInfoIfStale();

        float totalMs = estimateTotalMs(s);
        int stuttersPerMin = stuttersLastMinute();

        int fpsStatus = s.targetFps <= 0 ? OK : grade(s.targetFps - s.fps, s.targetFps * 0.05f, s.targetFps * 0.15f);
        int rttStatus = grade(s.rttMs, 10, 25);
        int lossStatus = grade(s.lossPct, 0.5f, 2f);
        int stutterStatus = grade(stuttersPerMin, 1, 5);
        int totalStatus = grade(totalMs, 20, 40);
        int overall = Math.max(Math.max(fpsStatus, rttStatus), Math.max(lossStatus, stutterStatus));

        SpannableStringBuilder sb = new SpannableStringBuilder();
        switch (level) {
            case LEVEL_MINIMAL:
                append(sb, "● ", color(overall));
                append(sb, String.format(Locale.US, "%.0f fps", s.fps), color(fpsStatus));
                append(sb, " · ", LABEL);
                append(sb, String.format(Locale.US, "%.0f ms", totalMs), color(totalStatus));
                break;

            case LEVEL_COMPACT:
                append(sb, String.format(Locale.US, "%.0f fps", s.fps), color(fpsStatus));
                sep(sb);
                append(sb, "rede ", LABEL);
                append(sb, s.rttMs + " ms", color(rttStatus));
                sep(sb);
                append(sb, "decod ", LABEL);
                append(sb, String.format(Locale.US, "%.1f ms", s.decodeMs), color(grade(s.decodeMs, 8, 15)));
                sep(sb);
                append(sb, "total ", LABEL);
                append(sb, String.format(Locale.US, "~%.0f ms", totalMs), color(totalStatus));
                sep(sb);
                append(sb, bitrateText(s), TEXT);
                sep(sb);
                append(sb, "perda ", LABEL);
                append(sb, String.format(Locale.US, "%.1f%%", s.lossPct), color(lossStatus));
                if (!netText.isEmpty()) {
                    sep(sb);
                    append(sb, netText, color(netStatus));
                }
                break;

            case LEVEL_DETAILED:
            default:
                row(sb, "FPS", String.format(Locale.US, "%.1f / %.0f", s.fps, s.targetFps), fpsStatus);
                row(sb, "Rede (ida+volta)", s.rttMs + " ms ±" + s.rttVarianceMs, rttStatus);
                row(sb, "Host (PC)", s.hostLatencyMs >= 0 ? String.format(Locale.US, "%.1f ms", s.hostLatencyMs) : "n/d",
                        s.hostLatencyMs >= 0 ? grade(s.hostLatencyMs, 8, 15) : OK);
                row(sb, "Decodificação", String.format(Locale.US, "%.1f ms", s.decodeMs), grade(s.decodeMs, 8, 15));
                row(sb, "Total estimado", String.format(Locale.US, "~%.0f ms", totalMs), totalStatus);
                row(sb, "Bitrate", bitrateText(s), OK);
                row(sb, "Perda", String.format(Locale.US, "%.2f%%", s.lossPct), lossStatus);
                row(sb, "Engasgos/min", String.valueOf(stuttersPerMin), stutterStatus);
                row(sb, "Vídeo", s.resolution + " " + s.codec, OK);
                append(sb, "Ritmo dos quadros · 30 s\n", LABEL);
                appendGraph(sb);
                sb.append('\n');
                if (!netText.isEmpty()) {
                    row(sb, "Conexão", netText, netStatus);
                }
                if (!deviceText.isEmpty()) {
                    append(sb, padLabel("Aparelho"), LABEL);
                    append(sb, deviceText, color(deviceStatus));
                }
                break;
        }
        return sb;
    }

    public void recordSnapshot(PcCloudStats s) {
        if (s == null) {
            return;
        }
        recordHistory(s);
        readDeviceInfoIfStale();
    }

    public static float estimateTotalLatencyMs(PcCloudStats s) {
        return s == null ? 0f : estimateTotalMs(s);
    }

    public int getStuttersLastMinute() {
        return stuttersLastMinute();
    }

    public int getGapHistoryCount() {
        return gapHistoryCount;
    }

    public float[] copyGapHistory(float[] out) {
        if (out == null || out.length < GRAPH_SECONDS) {
            out = new float[GRAPH_SECONDS];
        }
        System.arraycopy(frameGapHistoryMs, 0, out, 0, GRAPH_SECONDS);
        return out;
    }

    public String getNetText() {
        return netText;
    }

    public int getNetStatus() {
        return netStatus;
    }

    public String getDeviceText() {
        return deviceText;
    }

    public int getDeviceStatus() {
        return deviceStatus;
    }

    // Host processing + one-way network trip + decode. Display latency is not included.
    private static float estimateTotalMs(PcCloudStats s) {
        float host = Math.max(s.hostLatencyMs, 0);
        return host + s.rttMs / 2f + s.decodeMs;
    }

    private static String bitrateText(PcCloudStats s) {
        if (s.bitrateMbps < 0) {
            return String.format(Locale.US, "%.0f Mbps alvo", s.targetBitrateMbps);
        }
        return String.format(Locale.US, "%.1f/%.0f Mbps", s.bitrateMbps, s.targetBitrateMbps);
    }

    private void recordHistory(PcCloudStats s) {
        System.arraycopy(frameGapHistoryMs, 1, frameGapHistoryMs, 0, GRAPH_SECONDS - 1);
        frameGapHistoryMs[GRAPH_SECONDS - 1] = Math.max(s.maxFrameGapMs, 0);
        gapHistoryCount = Math.min(gapHistoryCount + 1, GRAPH_SECONDS);

        stutterHistory[stutterHistoryIndex] = s.stutters;
        stutterHistoryIndex = (stutterHistoryIndex + 1) % STUTTER_WINDOW_SECONDS;
    }

    private int stuttersLastMinute() {
        int total = 0;
        for (int v : stutterHistory) {
            total += v;
        }
        return total;
    }

    // One bar per second: height = worst gap between frames in that second, on an absolute
    // 0-66 ms scale (so 60 and 120 fps read the same). Amber from 34 ms, red from 50 ms.
    private void appendGraph(SpannableStringBuilder sb) {
        for (int i = 0; i < GRAPH_SECONDS; i++) {
            if (i < GRAPH_SECONDS - gapHistoryCount) {
                append(sb, " ", LABEL);
                continue;
            }
            float gapMs = frameGapHistoryMs[i];
            int idx = (int) (Math.min(gapMs, 66f) / 66f * (BARS.length - 1) + 0.5f);
            append(sb, String.valueOf(BARS[idx]), color(grade(gapMs, 34f, 50f)));
        }
    }

    @SuppressWarnings("deprecation")
    private void readDeviceInfoIfStale() {
        long now = SystemClock.uptimeMillis();
        if (lastDeviceReadMs != 0 && now - lastDeviceReadMs < 3000) {
            return;
        }
        lastDeviceReadMs = now;

        netText = "";
        netStatus = OK;
        try {
            boolean ethernet = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network active = cm != null ? cm.getActiveNetwork() : null;
                NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
                ethernet = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            }
            if (ethernet) {
                netText = "Cabo";
            } else {
                WifiManager wm = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
                WifiInfo info = wm != null ? wm.getConnectionInfo() : null;
                if (info != null && info.getRssi() > -127 && info.getLinkSpeed() > 0) {
                    int freq = info.getFrequency();
                    String band = freq >= 5925 ? "6G" : freq >= 4900 ? "5G" : "2.4G";
                    netText = String.format(Locale.US, "Wi-Fi %d dBm %s %dM", info.getRssi(), band, info.getLinkSpeed());
                    netStatus = Math.max(grade(-info.getRssi(), 60, 70), freq < 4900 ? WARN : OK);
                }
            }
        } catch (RuntimeException ignored) {
            // Connectivity info is best effort
        }

        deviceText = "";
        deviceStatus = OK;
        try {
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery != null) {
                int tempTenths = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                StringBuilder d = new StringBuilder();
                if (tempTenths != Integer.MIN_VALUE) {
                    float tempC = tempTenths / 10f;
                    d.append(String.format(Locale.US, "%.0f°C", tempC));
                    deviceStatus = grade(tempC, 40, 45);
                }
                if (level >= 0 && scale > 0) {
                    if (d.length() > 0) d.append(" · ");
                    d.append(level * 100 / scale).append('%');
                }
                deviceText = d.toString();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    int thermal = pm.getCurrentThermalStatus();
                    if (thermal >= PowerManager.THERMAL_STATUS_SEVERE) {
                        deviceStatus = BAD;
                        deviceText += " quente";
                    } else if (thermal >= PowerManager.THERMAL_STATUS_MODERATE) {
                        deviceStatus = Math.max(deviceStatus, WARN);
                        deviceText += " morno";
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Battery info is best effort
        }
    }

    private static int grade(float value, float warnAbove, float badAbove) {
        if (value > badAbove) return BAD;
        if (value > warnAbove) return WARN;
        return OK;
    }

    private static int color(int status) {
        switch (status) {
            case BAD: return RED;
            case WARN: return AMBER;
            default: return GREEN;
        }
    }

    private static void row(SpannableStringBuilder sb, String label, String value, int status) {
        append(sb, padLabel(label), LABEL);
        append(sb, value, color(status));
        sb.append('\n');
    }

    private static String padLabel(String label) {
        StringBuilder b = new StringBuilder(label);
        while (b.length() < 17) b.append(' ');
        return b.toString();
    }

    private static void sep(SpannableStringBuilder sb) {
        append(sb, " │ ", LABEL);
    }

    private static void append(SpannableStringBuilder sb, String text, int color) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(color), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
