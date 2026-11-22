package com.limelight.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * PC Cloud: exports what a "mini-app" needs to launch one game through PC Cloud, so a PC-side
 * script (tools/make-game-apps.ps1) can build a tiny launcher APK that shows up in the app drawer.
 *
 * Files go to Android/data/&lt;package&gt;/files/gamestubs/&lt;id&gt;/ (game.json + cover.png), which adb can
 * read without any storage permission.
 */
public class GameStubExporter {
    public static File export(Context context, ComputerDetails computer, NvApp app, Bitmap cover)
            throws IOException {
        File root = context.getExternalFilesDir("gamestubs");
        if (root == null) {
            throw new IOException("External storage is not available");
        }

        String id = stubId(computer, app);
        File dir = new File(root, id);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Could not create " + dir);
        }

        JSONObject json = new JSONObject();
        try {
            json.put("id", id);
            json.put("targetPackage", context.getPackageName());
            json.put("hostName", computer.name);
            json.put("hostUuid", computer.uuid);
            json.put("appName", app.getAppName());
            json.put("appUuid", app.getAppUUID() == null ? "" : app.getAppUUID());
            json.put("appId", String.valueOf(app.getAppId()));
            json.put("hdr", app.isHdrSupported());
        } catch (JSONException e) {
            throw new IOException(e);
        }
        try (OutputStream out = new FileOutputStream(new File(dir, "game.json"))) {
            out.write(json.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IOException(e);
        }

        File coverFile = new File(dir, "cover.png");
        if (cover != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && cover.getConfig() == Bitmap.Config.HARDWARE) {
                cover = cover.copy(Bitmap.Config.ARGB_8888, false);
            }
            try (OutputStream out = new FileOutputStream(coverFile)) {
                cover.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } else if (coverFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            coverFile.delete();
        }
        return dir;
    }

    /** Stable, package-name-safe id for one game on one PC. */
    public static String stubId(ComputerDetails computer, NvApp app) {
        String key = computer.uuid + "/" + app.getAppId();
        return "g" + Integer.toHexString(key.hashCode() & 0x7fffffff);
    }
}
