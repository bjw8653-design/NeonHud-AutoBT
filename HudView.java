package com.neonhud.navi;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

public final class HudView extends View {
    private final Prefs prefs;
    private final FrameSource source;

    public HudView(Context context) {
        super(context);
        this.source = new FrameSource();
        this.prefs = new Prefs(context);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        this.source.draw(canvas, getWidth(), getHeight(), this.prefs.color());
        postInvalidateDelayed(33L);
    }
}
