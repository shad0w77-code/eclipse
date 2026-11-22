package com.pccloud.gamestub;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Opens one game through PC Cloud, exactly like a PC Cloud home-screen shortcut does
 * (same ShortcutTrampoline activity and extras), then gets out of the way.
 */
public class LaunchActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent i = new Intent(Intent.ACTION_DEFAULT);
        i.setComponent(new ComponentName(getString(R.string.stub_target_package),
                "com.limelight.ShortcutTrampoline"));
        i.putExtra("Name", getString(R.string.stub_host_name));
        i.putExtra("UUID", getString(R.string.stub_host_uuid));
        i.putExtra("AppName", getString(R.string.stub_game_name));
        String appUuid = getString(R.string.stub_app_uuid);
        i.putExtra("AppUUID", appUuid.isEmpty() ? null : appUuid);
        i.putExtra("AppId", getString(R.string.stub_app_id));
        i.putExtra("HDR", getResources().getBoolean(R.bool.stub_hdr));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        try {
            startActivity(i);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Instale o PC Cloud para abrir este jogo", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
