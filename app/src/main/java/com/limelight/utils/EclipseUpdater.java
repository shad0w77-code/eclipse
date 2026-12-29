package com.limelight.utils;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import com.limelight.BuildConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Eclipse GitHub Release auto-updater for both phones (touch) and Android TV / Fire TV Stick (D-pad).
 * Checks shad0w77-code/eclipse latest release, picks the APK matching the device ABI, displays release
 * notes, downloads with progress + SHA-256 verification, and launches the Android package installer.
 */
public class EclipseUpdater {
    public static final String PREF_AUTO_CHECK = "pccloud_auto_update_check";
    private static final String PREF_IGNORED_TAG = "pccloud_ignored_update_tag";
    private static final String GITHUB_LATEST_API =
            "https://api.github.com/repos/shad0w77-code/eclipse/releases/latest";

    private static final int BG = 0xFF121B2E;
    private static final int SURFACE = 0xFF0B1220;
    private static final int BORDER = 0xFF1F2B45;
    private static final int CHIP = 0xFF1B2A44;
    private static final int ACCENT = 0xFF22D3EE;
    private static final int TEXT = 0xFFF1EFE8;
    private static final int SOFT = 0xFFB4B2A9;
    private static final int MUTED = 0xFF888780;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean checkedThisSession = false;
    private static volatile boolean checkInFlight = false;
    private static File pendingApkFile = null;
    private static boolean awaitingInstallPermission = false;

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final OkHttpClient DOWNLOAD_HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static class ReleaseInfo {
        String tagName;
        String versionName;
        String title;
        String notes;
        String assetName;
        String downloadUrl;
        String matchedAbi;
        long assetSize;
        String expectedSha256;
    }

    /** Called from AppView/PcView onResume: checks once per app session if enabled. */
    public static void maybeCheckOnStartup(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (resumePendingInstall(activity)) {
            return;
        }
        if (checkedThisSession || checkInFlight) {
            return;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        if (!prefs.getBoolean(PREF_AUTO_CHECK, true)) {
            return;
        }
        checkedThisSession = true;
        final WeakReference<Activity> ref = new WeakReference<>(activity);
        MAIN.postDelayed(() -> {
            Activity a = ref.get();
            if (a != null && !a.isFinishing() && !a.isDestroyed()) {
                checkForUpdates(a, false);
            }
        }, 1200);
    }

    /** If the user returned from "Allow from this source", launch the downloaded APK automatically. */
    public static boolean resumePendingInstall(Activity activity) {
        if (!awaitingInstallPermission || pendingApkFile == null || !pendingApkFile.exists()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !activity.getPackageManager().canRequestPackageInstalls()) {
            awaitingInstallPermission = false;
            return false;
        }
        awaitingInstallPermission = false;
        File apk = pendingApkFile;
        pendingApkFile = null;
        launchInstaller(activity, apk);
        return true;
    }

    public static void checkForUpdates(Activity activity, boolean manual) {
        if (activity == null || activity.isFinishing() || checkInFlight) {
            return;
        }
        checkInFlight = true;
        final WeakReference<Activity> ref = new WeakReference<>(activity);
        final Dialog loadingDialog = manual ? showLoadingDialog(activity, "Verificando atualizações...") : null;
        final Context appCtx = activity.getApplicationContext();

        new Thread(() -> {
            ReleaseInfo found = null;
            String errorMsg = null;
            try {
                Request req = new Request.Builder()
                        .url(GITHUB_LATEST_API)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "Eclipse-Android/" + BuildConfig.VERSION_NAME)
                        .build();
                try (Response resp = HTTP.newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new IOException("HTTP " + resp.code());
                    }
                    String jsonText = resp.body().string();
                    found = parseRelease(jsonText);
                }
            } catch (Exception e) {
                errorMsg = e.getMessage() != null ? e.getMessage() : "erro de conexão";
            } finally {
                checkInFlight = false;
            }

            final ReleaseInfo release = found;
            final String err = errorMsg;
            MAIN.post(() -> {
                dismissQuietly(loadingDialog);
                Activity a = ref.get();
                if (a == null || a.isFinishing() || a.isDestroyed()) {
                    return;
                }
                if (err != null) {
                    if (manual) {
                        Toast.makeText(a, "Não foi possível verificar atualizações (" + err + ")", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                if (release == null || release.downloadUrl == null) {
                    if (manual) {
                        Toast.makeText(a, "Nenhuma atualização compatível encontrada para este aparelho.", Toast.LENGTH_LONG).show();
                    }
                    return;
                }

                cleanOldUpdates(appCtx, release.assetName);

                if (compareVersions(release.versionName, BuildConfig.VERSION_NAME) <= 0) {
                    if (manual) {
                        Toast.makeText(a, "O Eclipse já está atualizado (v" + BuildConfig.VERSION_NAME + ").", Toast.LENGTH_SHORT).show();
                    }
                    return;
                }

                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(a);
                if (!manual && release.tagName.equals(prefs.getString(PREF_IGNORED_TAG, ""))) {
                    return;
                }
                showUpdateDialog(a, release);
            });
        }, "EclipseUpdater-Check").start();
    }

    private static ReleaseInfo parseRelease(String jsonText) throws Exception {
        JSONObject obj = new JSONObject(jsonText);
        if (obj.optBoolean("draft", false)) {
            return null;
        }
        ReleaseInfo info = new ReleaseInfo();
        info.tagName = obj.optString("tag_name", "").trim();
        info.versionName = stripVersionPrefix(info.tagName);
        if (info.versionName.isEmpty()) {
            return null;
        }
        info.title = obj.optString("name", "Eclipse " + info.versionName).trim();
        info.notes = obj.optString("body", "").trim();

        JSONArray assets = obj.optJSONArray("assets");
        if (assets == null || assets.length() == 0) {
            return null;
        }

        String sumsUrl = null;
        JSONObject matchedAsset = null;
        String matchedAbi = null;

        String[] abis = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                ? Build.SUPPORTED_ABIS
                : new String[]{Build.CPU_ABI};

        // 1) Find APK matching the preferred device ABI order
        for (String abi : abis) {
            if (abi == null) continue;
            String abiLower = abi.toLowerCase(Locale.US);
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "");
                String lower = name.toLowerCase(Locale.US);
                if (lower.equals("sha256sums.txt")) {
                    sumsUrl = asset.optString("browser_download_url", null);
                }
                if (lower.endsWith(".apk") && matchesAbiName(lower, abiLower)) {
                    matchedAsset = asset;
                    matchedAbi = abi;
                    break;
                }
            }
            if (matchedAsset != null) {
                break;
            }
        }

        // 2) Fallback: universal APK without explicit ABI suffix
        if (matchedAsset == null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "");
                String lower = name.toLowerCase(Locale.US);
                if (lower.endsWith(".apk") &&
                        !lower.contains("arm64-v8a") &&
                        !lower.contains("armeabi-v7a") &&
                        !lower.contains("x86_64") &&
                        !lower.contains("x86")) {
                    matchedAsset = asset;
                    matchedAbi = "universal";
                    break;
                }
            }
        }

        if (matchedAsset == null) {
            return null;
        }

        info.assetName = matchedAsset.optString("name", "");
        info.downloadUrl = matchedAsset.optString("browser_download_url", null);
        info.assetSize = matchedAsset.optLong("size", 0);
        info.matchedAbi = matchedAbi;

        // GitHub API exposes asset digest as "sha256:<hex>"
        String digest = matchedAsset.optString("digest", "");
        if (digest.startsWith("sha256:") && digest.length() > 7) {
            info.expectedSha256 = digest.substring(7).trim().toLowerCase(Locale.US);
        } else if (sumsUrl != null) {
            info.expectedSha256 = fetchSha256FromSums(sumsUrl, info.assetName);
        }
        return info;
    }

    private static boolean matchesAbiName(String assetLower, String abiLower) {
        if (abiLower.equals("x86")) {
            return assetLower.contains("-x86.") || assetLower.contains("_x86.") ||
                    (assetLower.contains("x86") && !assetLower.contains("x86_64"));
        }
        return assetLower.contains(abiLower);
    }

    private static String fetchSha256FromSums(String url, String assetName) {
        try {
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", "Eclipse-Android/" + BuildConfig.VERSION_NAME)
                    .build();
            try (Response resp = HTTP.newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    return null;
                }
                String[] lines = resp.body().string().split("\\r?\\n");
                for (String line : lines) {
                    String trimmed = line.trim();
                    if (trimmed.endsWith(assetName)) {
                        String[] parts = trimmed.split("\\s+");
                        if (parts.length >= 2 && parts[0].length() == 64) {
                            return parts[0].toLowerCase(Locale.US);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String stripVersionPrefix(String tag) {
        if (tag == null) return "";
        String s = tag.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        return s;
    }

    static int compareVersions(String remote, String local) {
        String rCore = remote.split("[-+]")[0];
        String lCore = local.split("[-+]")[0];
        String[] rParts = rCore.split("\\.");
        String[] lParts = lCore.split("\\.");
        int len = Math.max(rParts.length, lParts.length);
        for (int i = 0; i < len; i++) {
            int rv = i < rParts.length ? parseIntSafe(rParts[i]) : 0;
            int lv = i < lParts.length ? parseIntSafe(lParts[i]) : 0;
            if (rv != lv) {
                return Integer.compare(rv, lv);
            }
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- UI dialogs

    private static void showUpdateDialog(Activity activity, ReleaseInfo info) {
        Dialog dialog = createStyledDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 16));
        root.setBackground(rounded(BG, dp(activity, 16), BORDER, dp(activity, 1)));

        TextView badge = new TextView(activity);
        badge.setText("NOVA ATUALIZAÇÃO");
        badge.setTextColor(ACCENT);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        badge.setTypeface(badge.getTypeface(), Typeface.BOLD);
        badge.setLetterSpacing(0.08f);
        root.addView(badge);

        TextView title = new TextView(activity);
        title.setText(info.title.isEmpty() ? ("Eclipse v" + info.versionName) : info.title);
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setPadding(0, dp(activity, 4), 0, 0);
        root.addView(title);

        String sizeStr = info.assetSize > 0
                ? String.format(Locale.US, " · %.1f MB", info.assetSize / (1024f * 1024f))
                : "";
        String abiStr = info.matchedAbi != null ? (" · " + info.matchedAbi) : "";
        TextView meta = new TextView(activity);
        meta.setText("v" + BuildConfig.VERSION_NAME + "  →  v" + info.versionName + sizeStr + abiStr);
        meta.setTextColor(MUTED);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        meta.setPadding(0, dp(activity, 2), 0, dp(activity, 12));
        root.addView(meta);

        // Scrollable release notes box capped in height so it fits TV 720p & phones in landscape
        ScrollView notesScroll = new ScrollView(activity);
        notesScroll.setBackground(rounded(SURFACE, dp(activity, 10), BORDER, dp(activity, 1)));
        notesScroll.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        notesScroll.setFocusable(false);

        TextView notesView = new TextView(activity);
        notesView.setText(formatMarkdownNotes(info.notes.isEmpty()
                ? "Nova versão disponível no GitHub."
                : info.notes));
        notesView.setTextColor(SOFT);
        notesView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        notesView.setLineSpacing(dp(activity, 2), 1.05f);
        notesScroll.addView(notesView);

        int screenH = activity.getResources().getDisplayMetrics().heightPixels;
        int maxNotesH = Math.max(dp(activity, 90), Math.min(dp(activity, 220), Math.round(screenH * 0.36f)));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxNotesH);
        scrollLp.bottomMargin = dp(activity, 14);
        root.addView(notesScroll, scrollLp);

        // Buttons row (touch + D-pad friendly)
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        TextView ignoreBtn = dialogButton(activity, "Ignorar", false);
        ignoreBtn.setOnClickListener(v -> {
            PreferenceManager.getDefaultSharedPreferences(activity)
                    .edit().putString(PREF_IGNORED_TAG, info.tagName).apply();
            dialog.dismiss();
        });
        LinearLayout.LayoutParams ignLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ignLp.rightMargin = dp(activity, 8);
        buttons.addView(ignoreBtn, ignLp);

        TextView laterBtn = dialogButton(activity, "Agora não", false);
        laterBtn.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams latLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        latLp.rightMargin = dp(activity, 8);
        buttons.addView(laterBtn, latLp);

        TextView installBtn = dialogButton(activity, "Baixar e instalar", true);
        installBtn.setOnClickListener(v -> {
            dialog.dismiss();
            startDownloadAndInstall(activity, info);
        });
        buttons.addView(installBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(buttons);
        dialog.setContentView(root);
        dialog.setCancelable(true);
        dialog.show();
        sizeDialogWidth(activity, dialog, 500);
        installBtn.requestFocus();
    }

    private static void startDownloadAndInstall(Activity activity, ReleaseInfo info) {
        File cacheDir = getUpdatesDir(activity);
        if (!cacheDir.exists()) {
            cacheDir.mkdirs();
        }
        File apkFile = new File(cacheDir, info.assetName);

        // Reuse cached file if SHA-256 already matches
        if (apkFile.exists() && info.expectedSha256 != null &&
                info.expectedSha256.equalsIgnoreCase(sha256File(apkFile))) {
            promptOrInstall(activity, apkFile);
            return;
        }

        Dialog progressDialog = createStyledDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 16));
        root.setBackground(rounded(BG, dp(activity, 16), BORDER, dp(activity, 1)));

        TextView title = new TextView(activity);
        title.setText("Baixando Eclipse v" + info.versionName);
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        root.addView(title);

        TextView status = new TextView(activity);
        status.setText("Conectando ao GitHub...");
        status.setTextColor(MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        status.setPadding(0, dp(activity, 6), 0, dp(activity, 10));
        root.addView(status);

        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(CHIP));
        }
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 8));
        barLp.bottomMargin = dp(activity, 14);
        root.addView(bar, barLp);

        final Call[] callHolder = new Call[1];
        final boolean[] cancelled = new boolean[1];

        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.END);
        TextView cancelBtn = dialogButton(activity, "Cancelar", false);
        cancelBtn.setOnClickListener(v -> {
            cancelled[0] = true;
            if (callHolder[0] != null) {
                callHolder[0].cancel();
            }
            dismissQuietly(progressDialog);
        });
        row.addView(cancelBtn);
        root.addView(row);

        progressDialog.setContentView(root);
        progressDialog.setCancelable(false);
        progressDialog.show();
        sizeDialogWidth(activity, progressDialog, 420);
        cancelBtn.requestFocus();

        final WeakReference<Activity> ref = new WeakReference<>(activity);
        File tmpFile = new File(cacheDir, info.assetName + ".part");

        new Thread(() -> {
            try {
                Request req = new Request.Builder()
                        .url(info.downloadUrl)
                        .header("User-Agent", "Eclipse-Android/" + BuildConfig.VERSION_NAME)
                        .build();
                Call call = DOWNLOAD_HTTP.newCall(req);
                callHolder[0] = call;

                try (Response resp = call.execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new IOException("HTTP " + resp.code());
                    }
                    ResponseBody body = resp.body();
                    long total = body.contentLength() > 0 ? body.contentLength() : info.assetSize;
                    long downloaded = 0;
                    long lastUiUpdate = 0;
                    byte[] buf = new byte[16 * 1024];

                    try (InputStream in = body.byteStream();
                         FileOutputStream out = new FileOutputStream(tmpFile)) {
                        int read;
                        while ((read = in.read(buf)) != -1) {
                            if (cancelled[0]) {
                                throw new IOException("cancelado");
                            }
                            out.write(buf, 0, read);
                            downloaded += read;
                            long now = System.currentTimeMillis();
                            if (now - lastUiUpdate >= 120 || downloaded == total) {
                                lastUiUpdate = now;
                                final long dl = downloaded;
                                final long tot = total;
                                MAIN.post(() -> {
                                    if (tot > 0) {
                                        int pct = (int) Math.min(100, (dl * 100L) / tot);
                                        bar.setIndeterminate(false);
                                        bar.setProgress(pct);
                                        status.setText(String.format(Locale.US,
                                                "%d%%  ·  %.1f / %.1f MB",
                                                pct, dl / (1024f * 1024f), tot / (1024f * 1024f)));
                                    } else {
                                        bar.setIndeterminate(true);
                                        status.setText(String.format(Locale.US,
                                                "%.1f MB baixados...", dl / (1024f * 1024f)));
                                    }
                                });
                            }
                        }
                    }
                }

                MAIN.post(() -> status.setText("Verificando integridade (SHA-256)..."));

                if (info.expectedSha256 != null && !info.expectedSha256.isEmpty()) {
                    String actualSha = sha256File(tmpFile);
                    if (!info.expectedSha256.equalsIgnoreCase(actualSha)) {
                        tmpFile.delete();
                        throw new IOException("Arquivo corrompido (SHA-256 inválido)");
                    }
                }

                if (apkFile.exists()) {
                    apkFile.delete();
                }
                if (!tmpFile.renameTo(apkFile)) {
                    throw new IOException("Falha ao mover arquivo baixado");
                }

                MAIN.post(() -> {
                    dismissQuietly(progressDialog);
                    Activity a = ref.get();
                    if (a != null && !a.isFinishing() && !a.isDestroyed()) {
                        promptOrInstall(a, apkFile);
                    }
                });
            } catch (Exception e) {
                tmpFile.delete();
                final String msg = e.getMessage() != null ? e.getMessage() : "erro no download";
                MAIN.post(() -> {
                    dismissQuietly(progressDialog);
                    Activity a = ref.get();
                    if (a != null && !a.isFinishing() && !cancelled[0]) {
                        Toast.makeText(a, "Erro ao baixar atualização: " + msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "EclipseUpdater-Download").start();
    }

    private static void promptOrInstall(Activity activity, File apkFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !activity.getPackageManager().canRequestPackageInstalls()) {
            pendingApkFile = apkFile;
            awaitingInstallPermission = true;
            Dialog d = createStyledDialog(activity);
            LinearLayout root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 16));
            root.setBackground(rounded(BG, dp(activity, 16), BORDER, dp(activity, 1)));

            TextView title = new TextView(activity);
            title.setText("Permitir instalação");
            title.setTextColor(TEXT);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            title.setTypeface(title.getTypeface(), Typeface.BOLD);
            root.addView(title);

            TextView body = new TextView(activity);
            body.setText("Ative \"Permitir desta fonte\" para o Eclipse e volte ao app para concluir a instalação da atualização.");
            body.setTextColor(SOFT);
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            body.setPadding(0, dp(activity, 8), 0, dp(activity, 14));
            root.addView(body);

            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.END);
            TextView cancel = dialogButton(activity, "Cancelar", false);
            cancel.setOnClickListener(v -> {
                awaitingInstallPermission = false;
                pendingApkFile = null;
                d.dismiss();
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = dp(activity, 8);
            row.addView(cancel, cLp);

            TextView open = dialogButton(activity, "Abrir configurações", true);
            open.setOnClickListener(v -> {
                d.dismiss();
                openUnknownSourcesSettings(activity, apkFile);
            });
            row.addView(open);
            root.addView(row);

            d.setContentView(root);
            d.show();
            sizeDialogWidth(activity, d, 440);
            open.requestFocus();
            return;
        }
        launchInstaller(activity, apkFile);
    }

    private static void openUnknownSourcesSettings(Activity activity, File apkFile) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(i);
                return;
            }
        } catch (ActivityNotFoundException ignored) {
        }
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(i);
        } catch (ActivityNotFoundException e) {
            // Fire OS / custom TV launchers may not expose the permission screen: try launching installer directly
            launchInstaller(activity, apkFile);
        }
    }

    private static void launchInstaller(Activity activity, File apkFile) {
        try {
            Uri uri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? FileProvider.getUriForFile(activity, BuildConfig.APPLICATION_ID + ".fileprovider", apkFile)
                    : Uri.fromFile(apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(activity, "Não foi possível abrir o instalador: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static Dialog showLoadingDialog(Activity activity, String message) {
        Dialog dialog = createStyledDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18));
        root.setBackground(rounded(BG, dp(activity, 14), BORDER, dp(activity, 1)));

        ProgressBar spinner = new ProgressBar(activity);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            spinner.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        }
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 26));
        spLp.rightMargin = dp(activity, 14);
        root.addView(spinner, spLp);

        TextView tv = new TextView(activity);
        tv.setText(message);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        root.addView(tv);

        dialog.setContentView(root);
        dialog.setCancelable(false);
        dialog.show();
        return dialog;
    }

    private static Dialog createStyledDialog(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
        }
        return dialog;
    }

    private static void sizeDialogWidth(Activity activity, Dialog dialog, int maxWidthDp) {
        if (dialog.getWindow() == null) return;
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int target = Math.min(dp(activity, maxWidthDp), Math.round(screenW * 0.90f));
        dialog.getWindow().setLayout(target, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static void dismissQuietly(Dialog d) {
        try {
            if (d != null && d.isShowing()) {
                d.dismiss();
            }
        } catch (Exception ignored) {
        }
    }

    private static TextView dialogButton(Activity activity, String label, boolean primary) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(btn.getTypeface(), Typeface.BOLD);
        btn.setPadding(dp(activity, 14), dp(activity, 9), dp(activity, 14), dp(activity, 9));
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setClickable(true);

        int r = dp(activity, 10);
        GradientDrawable normal = rounded(primary ? ACCENT : CHIP, r, primary ? ACCENT : BORDER, dp(activity, 1));
        GradientDrawable focused = rounded(primary ? 0xFF67E8F9 : CHIP, r, TEXT, dp(activity, 2));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, focused);
        bg.addState(new int[]{android.R.attr.state_pressed}, focused);
        bg.addState(new int[]{}, normal);
        btn.setBackground(bg);
        btn.setTextColor(primary ? SURFACE : TEXT);
        return btn;
    }

    private static CharSequence formatMarkdownNotes(String md) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = md.replace("\r\n", "\n").split("\n");
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i].trim();
            if (raw.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                continue;
            }
            if (raw.startsWith("### ")) {
                appendStyledLine(out, raw.substring(4), ACCENT, true);
            } else if (raw.startsWith("## ")) {
                appendStyledLine(out, raw.substring(3), TEXT, true);
            } else if (raw.startsWith("# ")) {
                appendStyledLine(out, raw.substring(2), TEXT, true);
            } else if (raw.startsWith("- ") || raw.startsWith("* ")) {
                out.append("• ");
                appendInlineMarkdown(out, raw.substring(2));
            } else {
                appendInlineMarkdown(out, raw);
            }
            if (i < lines.length - 1) {
                out.append('\n');
            }
        }
        return out;
    }

    private static void appendStyledLine(SpannableStringBuilder out, String text, int color, boolean bold) {
        int start = out.length();
        out.append(text.replace("`", "").replace("**", ""));
        int end = out.length();
        out.setSpan(new ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (bold) {
            out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static void appendInlineMarkdown(SpannableStringBuilder out, String line) {
        int i = 0;
        while (i < line.length()) {
            if (line.startsWith("**", i)) {
                int end = line.indexOf("**", i + 2);
                if (end > i + 2) {
                    int start = out.length();
                    out.append(line.substring(i + 2, end).replace("`", ""));
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(TEXT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            if (line.charAt(i) == '`') {
                int end = line.indexOf('`', i + 1);
                if (end > i + 1) {
                    int start = out.length();
                    out.append(line.substring(i + 1, end));
                    out.setSpan(new ForegroundColorSpan(ACCENT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            out.append(line.charAt(i));
            i++;
        }
    }

    private static File getUpdatesDir(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return new File(context.getCacheDir(), "updates");
        }
        File ext = context.getExternalCacheDir();
        return new File(ext != null ? ext : context.getCacheDir(), "updates");
    }

    private static void cleanOldUpdates(Context context, String keepFileName) {
        File dir = getUpdatesDir(context);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && !f.getName().equals(keepFileName)) {
                f.delete();
            }
        }
    }

    private static String sha256File(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
            byte[] hash = md.digest();
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static GradientDrawable rounded(int fill, int radius, int stroke, int strokeWidth) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (strokeWidth > 0) {
            d.setStroke(strokeWidth, stroke);
        }
        return d;
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
