package com.neonhud.navi;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;

public final class HudActivity extends Activity {
    private HudView view;

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        this.view = new HudView(this);
        setContentView(this.view);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            this.view.setSystemUiVisibility(5894);
        }
    }
}
