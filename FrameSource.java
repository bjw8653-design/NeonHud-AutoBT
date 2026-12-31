package com.neonhud.navi;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class FrameSource {
    private static final Turn[] DEMO = {Turn.LEFT, Turn.RIGHT, Turn.SLIGHT_RIGHT, Turn.UTURN, Turn.SLIGHT_LEFT, Turn.STRAIGHT, Turn.ARRIVE};
    private Bitmap demoLanes;
    private long last;
    private final HudScene scene = new HudScene();
    private final AndroidPen pen = new AndroidPen();
    private final HudFrame f = new HudFrame();
    private final SimpleDateFormat clock = new SimpleDateFormat("h:mm", Locale.KOREA);
    private float shown = -1.0f;

    public void draw(Canvas canvas, int w, int h, int color) {
        long now = SystemClock.elapsedRealtime();
        float dt = this.last == 0 ? 0.0f : Math.min(0.2f, (now - this.last) / 1000.0f);
        this.last = now;
        this.f.color = color;
        this.f.speedKmh = NaviState.speed();
        this.pen.icon = null;
        this.pen.road = null;
        this.pen.next = null;
        this.pen.lanes = null;
        this.pen.camera = null;
        this.pen.place = null;
        this.f.laneDistance = "";
        this.f.next = "";
        this.f.clock = this.clock.format(new Date());
        NaviState.Camera camera = NaviState.camera;
        this.f.cam = camera != null && now - camera.at < 2500;
        this.f.camLimit = 0;
        this.f.camKind = "";
        this.f.camMeters = -1.0f;
        if (this.f.cam) {
            this.f.camLimit = camera.limit;
            this.f.camKind = camera.kind;
            this.pen.camera = camera.label;
            if (camera.meters >= 0) {
                this.f.camMeters = Math.max(0.0f, camera.meters - ((Math.min(now - camera.metersAt, 5000L) * (Math.max(0, this.f.speedKmh) / 3.6f)) / 1000.0f));
            }
        }
        this.f.over = now - NaviState.redAt < 2200 || (this.f.cam && this.f.camLimit > 0 && this.f.speedKmh > this.f.camLimit);
        boolean hasPlace = now - NaviState.placeAt < 8000;
        this.f.place = hasPlace ? NaviState.place : "";
        this.pen.place = (hasPlace && this.f.place.isEmpty()) ? NaviState.placeImage : null;
        this.f.arrived = now - NaviState.arrivedAt < 4000 ? NaviState.arrived : "";
        this.f.arrivedInfo = NaviState.arrivedInfo;
        this.f.active = false;
        this.f.stale = false;
        if (NaviState.demo()) {
            demo(now - NaviState.demoStart, dt);
        } else {
            live(now, dt);
        }
        this.f.hasIcon = this.pen.icon != null;
        this.f.hasRoadImage = this.pen.road != null;
        this.f.hasPlaceImage = this.pen.place != null;
        this.f.hasCamLabel = this.pen.camera != null;
        this.f.hasNextIcon = this.pen.next != null;
        this.f.laneAspect = this.pen.lanes == null ? 0.0f : ((float) this.pen.lanes.getWidth()) / ((float) this.pen.lanes.getHeight());
        canvas.drawColor(-16777216);
        this.pen.canvas = canvas;
        this.scene.draw(this.pen, w, h, this.f, dt);
    }

    private void live(long now, float dt) {
        boolean stale = true;
        NaviState.Guide guide = NaviState.guide;
        if (guide != null) {
            long age = now - guide.at;
            this.f.active = true;
            this.f.turn = guide.turn;
            this.f.distance = guide.text.distance;
            this.f.road = guide.text.road;
            this.f.remain = guide.text.remain;
            this.f.eta = guide.text.eta;
            this.f.duration = guide.text.duration;
            if (this.f.speedKmh >= 15) {
                if (age <= 15000) {
                    stale = false;
                }
            } else if (this.f.speedKmh >= 0 || age <= 90000) {
                stale = false;
            }
            this.f.stale = stale;
            ease(Math.max(0.0f, guide.text.distanceM - (((Math.max(0, this.f.speedKmh) / 3.6f) * Math.min(age, 3000L)) / 1000.0f)), dt);
            this.pen.icon = guide.icon;
            this.pen.road = guide.roadImage;
            this.pen.next = guide.nextIcon;
            this.pen.lanes = guide.lanes;
            this.f.laneDistance = guide.laneDistance;
            this.f.next = guide.nextDistance;
            return;
        }
        this.f.message = NaviState.hint;
        this.shown = -1.0f;
    }

    private void ease(float target, float dt) {
        if (this.shown < 0.0f || target > this.shown + 30.0f || target < this.shown - 150.0f) {
            this.shown = target;
        } else {
            this.shown += (target - this.shown) * Math.min(1.0f, 3.0f * dt);
        }
        this.f.meters = this.shown;
    }

    private void demo(long elapsed, float dt) {
        int idx = (int) ((elapsed / 15000L) % ((long) DEMO.length));
        this.f.active = true;
        this.f.turn = DEMO[idx];
        this.f.meters = Math.max(20.0f, 300.0f - (((elapsed % 15000L) / 1000.0f) * 22.0f));
        this.f.distance = (Math.round(this.f.meters / 10.0f) * 10) + "m";
        this.f.road = "데모 · " + DEMO[idx].label;
        this.f.eta = "오후 2:30";
        this.f.remain = "26km";
        this.f.duration = "39분";
        this.f.next = "300m";
        long phase = elapsed % 15000L;
        if (phase > 3000L) {
            this.pen.lanes = demoLanes();
            this.f.laneDistance = this.f.distance;
        }
        this.f.speedKmh = phase > 12500L ? 0 : (idx % 2 == 0 ? 62 : 48);
        this.f.place = (elapsed / 4000L) % 2 == 0 ? "금천구 가산동" : "데모 목적지";
        this.f.cam = phase > 4000L && phase < 12000L;
        this.f.camLimit = 50;
        this.f.camKind = "과속단속";
        this.f.camMeters = (12000L - phase) / 20.0f;
        this.f.over = this.f.cam && this.f.speedKmh > this.f.camLimit;
        this.f.arrived = (this.f.turn != Turn.ARRIVE || phase <= 10000L) ? "" : "데모 목적지";
        this.f.arrivedInfo = "26km · 39분";
    }

    private Bitmap demoLanes() {
        if (this.demoLanes != null) {
            return this.demoLanes;
        }
        Bitmap bmp = Bitmap.createBitmap(300, 80, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 4; i++) {
            float x = (i * 75) + 37;
            Path path = new Path();
            path.moveTo(x, 2.0f);
            path.lineTo(x + 20.0f, 34.0f);
            path.lineTo(x + 6.0f, 28.0f);
            path.lineTo(x + 6.0f, 78.0f);
            path.lineTo(x - 6.0f, 78.0f);
            path.lineTo(x - 6.0f, 28.0f);
            path.lineTo(x - 20.0f, 34.0f);
            path.close();
            paint.setColor(i == 2 ? -1 : -11115920);
            canvas.drawPath(path, paint);
        }
        this.demoLanes = bmp;
        return bmp;
    }

    private static final class AndroidPen implements Pen {
        Bitmap camera;
        Canvas canvas;
        Bitmap icon;
        Bitmap lanes;
        Bitmap next;
        Bitmap place;
        Bitmap road;
        private float vh;
        private float vw;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Path path = new Path();
        private final RectF box = new RectF();
        private final Paint light = new Paint(Paint.DITHER_FLAG);

        AndroidPen() {
            this.line.setStyle(Paint.Style.STROKE);
            this.line.setStrokeCap(Paint.Cap.ROUND);
            this.line.setStrokeJoin(Paint.Join.ROUND);
        }

        private Path path(float[] pts, boolean closed) {
            this.path.rewind();
            this.path.moveTo(pts[0], pts[1]);
            for (int i = 2; i < pts.length; i += 2) {
                this.path.lineTo(pts[i], pts[i + 1]);
            }
            if (closed) {
                this.path.close();
            }
            return this.path;
        }

        @Override
        public void fill(float[] pts, int color) {
            this.fill.setColor(color);
            this.canvas.drawPath(path(pts, true), this.fill);
        }

        @Override
        public void line(float[] pts, float width, int color, boolean closed) {
            this.line.setColor(color);
            this.line.setStrokeWidth(width);
            this.canvas.drawPath(path(pts, closed), this.line);
        }

        private void font(float size, boolean bold) {
            this.text.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            this.text.setTextSize(size);
        }

        @Override
        public void text(String s, float x, float y, float size, int align, int color, boolean bold) {
            font(size, bold);
            this.text.setColor(color);
            Paint.Align a = align < 0 ? Paint.Align.LEFT : (align > 0 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            this.text.setTextAlign(a);
            this.canvas.drawText(s, x, y, this.text);
        }

        @Override
        public float textWidth(String s, float size, boolean bold) {
            font(size, bold);
            return this.text.measureText(s);
        }

        @Override
        public void icon(int which, float x, float y, float size) {
            Bitmap b = which == NEXT ? this.next : this.icon;
            if (b != null) {
                float scale = size / Math.max(b.getWidth(), b.getHeight());
                float bw = b.getWidth() * scale;
                float bh = b.getHeight() * scale;
                this.box.set(((size - bw) / 2.0f) + x, ((size - bh) / 2.0f) + y, ((size + bw) / 2.0f) + x, ((size + bh) / 2.0f) + y);
                this.bmp.setColorFilter(null);
                this.canvas.drawBitmap(b, (Rect) null, this.box, this.bmp);
            }
        }

        @Override
        public void lanes(float x, float y, float w, float h) {
            if (this.lanes != null) {
                this.box.set(x, y, x + w, y + h);
                this.bmp.setColorFilter(null);
                this.canvas.drawBitmap(this.lanes, (Rect) null, this.box, this.bmp);
            }
        }

        @Override
        public void label(int which, float x, float y, float maxW, float maxH, int align, int color) {
            Bitmap b = which == ROAD ? this.road : (which == PLACE ? this.place : this.camera);
            if (b != null) {
                float scale = Math.min(maxH / b.getHeight(), maxW / b.getWidth());
                float bw = b.getWidth() * scale;
                float left = x - (((align + 1) * bw) / 2.0f);
                this.box.set(left, y - (b.getHeight() * scale), left + bw, y);
                this.bmp.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                this.canvas.drawBitmap(b, (Rect) null, this.box, this.bmp);
            }
        }

        @Override
        public void vignette(float w, float h, int color, float alpha) {
            if (this.vw != w || this.vh != h) {
                this.vw = w;
                this.vh = h;
                int rgb = color & 16777215;
                RadialGradient grad = new RadialGradient(
                        0.0f, 0.0f, 1.0f,
                        new int[]{rgb, 805306368 | rgb, (-1879048192) | rgb, rgb | (-16777216)},
                        new float[]{0.25f, 0.55f, 0.8f, 1.0f},
                        Shader.TileMode.CLAMP
                );
                Matrix m = new Matrix();
                m.setScale(0.66f * w, 0.68f * h);
                m.postTranslate(w / 2.0f, h / 2.0f);
                grad.setLocalMatrix(m);
                this.light.setShader(grad);
                this.light.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            }
            this.light.setAlpha((int) (255.0f * Math.max(0.0f, Math.min(1.0f, alpha))));
            this.canvas.drawRect(0.0f, 0.0f, w, h, this.light);
        }
    }
}
