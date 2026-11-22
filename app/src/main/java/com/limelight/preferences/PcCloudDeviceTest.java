package com.limelight.preferences;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PC Cloud "Test this device": checks the screen, the hardware video decoder and the current
 * network link, and recommends a resolution / frame rate / bitrate for this device.
 *
 * It can't measure the real throughput to the PC without a heavy stream, so the bitrate is an
 * estimate from the link quality; the bitrate advisor refines it after real sessions.
 */
public class PcCloudDeviceTest {

    public static class Result {
        public int width, height, fps, bitrateKbps;
        public String report;
    }

    private static final int MAX_KBPS = 150_000;

    public static Result run(Context context) {
        StringBuilder r = new StringBuilder();

        // 1) Screen
        int[] nativeMode = PreferenceConfiguration.getNativeMode(context);
        int nw = nativeMode != null ? nativeMode[0] : 1920;
        int nh = nativeMode != null ? nativeMode[1] : 1080;
        int nfps = nativeMode != null ? nativeMode[2] : 60;
        r.append(String.format(Locale.US, "Tela: %dx%d, até %d Hz\n", nw, nh, nfps));

        // 2) Hardware decoder (HEVC preferred, AV1 reported if present)
        MediaCodecInfo.VideoCapabilities hevc = findHardwareDecoder("video/hevc");
        MediaCodecInfo.VideoCapabilities av1 = findHardwareDecoder("video/av01");
        MediaCodecInfo.VideoCapabilities caps = hevc != null ? hevc : findHardwareDecoder("video/avc");
        r.append("Decodificador: ")
                .append(hevc != null ? "HEVC" : (caps != null ? "H.264" : "não encontrado"))
                .append(av1 != null ? " + AV1" : "")
                .append('\n');

        // Candidates from best to cheapest; pick the first one the decoder can handle
        List<int[]> candidates = new ArrayList<>();
        candidates.add(new int[]{nw, nh, nfps});
        if (nfps > 60) candidates.add(new int[]{nw, nh, 60});
        addIfSmaller(candidates, 2560, 1440, nw, nh, nfps);
        addIfSmaller(candidates, 2560, 1440, nw, nh, 60);
        addIfSmaller(candidates, 1920, 1080, nw, nh, nfps);
        addIfSmaller(candidates, 1920, 1080, nw, nh, 60);
        candidates.add(new int[]{Math.min(nw, 1280), Math.min(nh, 720), 60});

        int[] pick = candidates.get(candidates.size() - 1);
        for (int[] c : candidates) {
            if (caps == null || decoderHandles(caps, c[0], c[1], c[2])) {
                pick = c;
                break;
            }
        }
        if (pick[0] != nw || pick[2] != nfps) {
            r.append(String.format(Locale.US, "O decodificador não garante %dx%d a %d fps\n", nw, nh, nfps));
        }

        // 3) Network
        int capKbps = MAX_KBPS;
        String net = "desconhecida";
        try {
            boolean ethernet = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network active = cm != null ? cm.getActiveNetwork() : null;
                NetworkCapabilities nc = active != null ? cm.getNetworkCapabilities(active) : null;
                ethernet = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            }
            if (ethernet) {
                net = "cabo";
            } else {
                WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                @SuppressWarnings("deprecation")
                WifiInfo wi = wm != null ? wm.getConnectionInfo() : null;
                if (wi != null && wi.getLinkSpeed() > 0) {
                    int link = wi.getLinkSpeed();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wi.getRxLinkSpeedMbps() > 0) {
                        link = Math.min(link, wi.getRxLinkSpeedMbps());
                    }
                    int freq = wi.getFrequency();
                    int rssi = wi.getRssi();
                    String band = freq >= 5925 ? "6 GHz" : freq >= 4900 ? "5 GHz" : "2,4 GHz";
                    net = String.format(Locale.US, "Wi-Fi %s, sinal %d dBm, link %d Mbps", band, rssi, link);

                    // Real throughput is well below the PHY rate; ~30% is a safe streaming budget
                    capKbps = Math.min(capKbps, link * 300);
                    if (freq < 4900) capKbps = Math.min(capKbps, 30_000);
                    if (rssi < -75) capKbps = capKbps / 2;
                    else if (rssi < -67) capKbps = capKbps * 3 / 4;

                    if (freq < 4900) r.append("Dica: use o Wi-Fi de 5 GHz para mais qualidade\n");
                    if (rssi < -67) r.append("Dica: o sinal está fraco; aproxime o aparelho do roteador\n");
                }
            }
        } catch (RuntimeException ignored) {
            // Network info is best effort
        }
        r.insert(0, "Rede: " + net + "\n");

        // 4) Bitrate: a generous budget for the chosen mode, limited by the network estimate
        String res = pick[0] + "x" + pick[1];
        int base = PreferenceConfiguration.getDefaultBitrate(res, Integer.toString(pick[2]));
        int bitrate = Math.min(Math.round(base * 1.25f), capKbps);
        bitrate = Math.max(10_000, Math.min(MAX_KBPS, Math.round(bitrate / 5000f) * 5000));

        Result result = new Result();
        result.width = pick[0];
        result.height = pick[1];
        result.fps = pick[2];
        result.bitrateKbps = bitrate;
        r.append(String.format(Locale.US, "\nRecomendado: %s a %d fps, %d Mbps", res, pick[2], bitrate / 1000));
        r.append("\n\nO bitrate é uma estimativa pela qualidade da rede; depois de jogar, o PC Cloud pode sugerir um ajuste fino.");
        result.report = r.toString();
        return result;
    }

    private static void addIfSmaller(List<int[]> list, int w, int h, int nw, int nh, int fps) {
        if ((long) w * h < (long) nw * nh) {
            list.add(new int[]{w, h, fps});
        }
    }

    private static boolean decoderHandles(MediaCodecInfo.VideoCapabilities caps, int w, int h, int fps) {
        try {
            if (caps.areSizeAndRateSupported(w, h, fps)) {
                return true;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                List<MediaCodecInfo.VideoCapabilities.PerformancePoint> points = caps.getSupportedPerformancePoints();
                if (points != null) {
                    MediaCodecInfo.VideoCapabilities.PerformancePoint wanted =
                            new MediaCodecInfo.VideoCapabilities.PerformancePoint(w, h, fps);
                    for (MediaCodecInfo.VideoCapabilities.PerformancePoint p : points) {
                        if (p.covers(wanted)) {
                            return true;
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private static MediaCodecInfo.VideoCapabilities findHardwareDecoder(String mime) {
        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (info.isEncoder()) continue;
            String name = info.getName().toLowerCase(Locale.ROOT);
            boolean software = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? info.isSoftwareOnly()
                    : (name.startsWith("omx.google.") || name.startsWith("c2.android."));
            if (software || name.contains("secure")) continue;
            for (String type : info.getSupportedTypes()) {
                if (type.equalsIgnoreCase(mime)) {
                    MediaCodecInfo.VideoCapabilities vc = info.getCapabilitiesForType(type).getVideoCapabilities();
                    if (vc != null) return vc;
                }
            }
        }
        return null;
    }
}
