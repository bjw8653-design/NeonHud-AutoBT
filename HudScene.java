package com.neonhud.navi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class HudScene {
    private static final int ALERT = -7859;
    private static final int AMBER = -20448;
    private static final float CAM = 2.7f;
    private static final float[] CH_U = {0.8f, -0.1f, -0.75f, 0.15f, -0.75f, -0.1f};
    private static final float[] CH_V = {0.0f, 0.95f, 0.95f, 0.0f, -0.95f, -0.95f};
    private static final float HALF = 1.35f;
    private static final float NEAR = 1.5f;
    private static final int RED = -50384;
    private static final int WHITE = -1;
    private float anim;
    private float bendAngle;
    private float bendAt;
    private float bendR;
    private float clock;
    private float cx;
    private float flow;
    private float focal;
    private float h;
    private float hy;
    private Pen pen;
    private float tail;
    private float w;
    private float warn;

    private static final class Shape {
        int[] colors;
        int lineC;
        float lineW;
        float[] outline;
        float[][] parts;
        float z;
    }

    public void draw(Pen pen, float w, float h, HudFrame frame, float dt) {
        this.pen = pen;
        this.w = w;
        this.h = h;
        boolean landscape = this.w > this.h;
        float unit = landscape ? this.h : this.w * 0.62f;
        this.cx = landscape ? this.w * 0.52f : this.w * 0.5f;
        this.hy = landscape ? this.h * 0.45f : this.h * 0.46f;
        this.focal = 0.95f * unit;
        this.clock = (this.clock + dt) % 3600.0f;
        this.warn = (((frame.over ? 1 : 0) - this.warn) * Math.min(1.0f, 4.0f * dt)) + this.warn;
        if (!frame.arrived.isEmpty()) {
            this.anim = (this.anim + (5.0f * dt)) % 10000.0f;
            arrival(frame, unit);
        } else if (!frame.active) {
            if (frame.speedKmh != 0) {
                this.flow = (this.flow + (4.5f * dt)) % 2300.0f;
            }
            road(Turn.STRAIGHT, 600.0f, mix(frame.color, -16777216, 0.45f));
            this.pen.text(frame.message, this.w / 2.0f, this.h * 0.36f, 0.07f * unit, 0, fade(frame.color, 0.9f), true);
            clock(frame, unit);
            place(frame, unit, this.w * 0.05f);
            camera(frame, unit);
            speed(frame, unit);
        } else {
            float step = (((1.0f - clamp(frame.meters / 300.0f, 0.0f, 1.0f)) * 5.5f) + 4.5f) * dt;
            if (frame.speedKmh != 0) {
                this.flow = (this.flow + step) % 2300.0f;
            }
            this.anim = (step + this.anim) % 10000.0f;
            road(frame.turn == Turn.UNKNOWN ? Turn.STRAIGHT : frame.turn, frame.meters, frame.color);
            texts(frame, unit, landscape);
        }
        if (this.warn > 0.01f) {
            this.pen.vignette(this.w, this.h, RED, (0.62f + (0.38f * ((float) Math.sin(((((double) this.clock) * Math.PI) * 2.0d) / 1.3d)))) * this.warn);
        }
    }

    private void arrival(HudFrame frame, float unit) {
        road(Turn.ARRIVE, 110.0f, frame.color);
        float top = this.w > this.h ? 0.0f : this.h * 0.12f;
        this.pen.text("목적지 도착", margin(), (0.125f * unit) + top, 0.095f * unit, -1, AMBER, true);
        float size = unit * 0.135f;
        while (size > 0.08f * unit && this.pen.textWidth(frame.arrived, size, true) > this.w * 0.92f) {
            size -= 0.005f * unit;
        }
        this.pen.text(fit(frame.arrived, this.w * 0.92f, size), this.w / 2.0f, (0.29f * unit) + top, size, 0, WHITE, true);
        this.pen.text(frame.arrivedInfo, this.w / 2.0f, (0.39f * unit) + top, 0.075f * unit, 0, frame.color, true);
        clock(frame, unit);
        speed(frame, unit);
    }

    private void road(Turn turn, float meters, int color) {
        boolean isArrive = turn == Turn.ARRIVE;
        this.bendAngle = (float) Math.toRadians(turn.angle);
        this.bendR = turn == Turn.UTURN ? 2.6f : 2.2f;
        this.bendAt = 4.2f + (30.0f * ((float) Math.pow(clamp(meters / 350.0f, 0.0f, 1.0f), 0.85d)));
        this.tail = isArrive ? 0.0f : 13.0f;
        float totalLen = (this.bendR * Math.abs(this.bendAngle)) + this.bendAt + this.tail;
        edge(color, totalLen, -HALF);
        edge(color, totalLen, HALF);
        ArrayList<Shape> shapes = new ArrayList<>();
        for (float d = (this.flow % 2.3f) + NEAR; d < totalLen; d += 2.3f) {
            float alpha = (d > this.bendAt - 1.0f ? 1.0f : 0.72f)
                    * clamp((totalLen - d) / 4.0f, 0.0f, 1.0f)
                    * clamp((d - NEAR) / NEAR, 0.0f, 1.0f);
            Shape s = chevron(d, color, alpha);
            if (s != null) {
                shapes.add(s);
            }
        }
        if (isArrive) {
            ring(color);
        }
        Collections.sort(shapes, new Comparator<Shape>() {
            @Override
            public int compare(Shape a, Shape b) {
                return Float.compare(b.z, a.z);
            }
        });
        for (Shape shape : shapes) {
            for (int i = 0; i < shape.parts.length; i++) {
                this.pen.fill(shape.parts[i], shape.colors[i]);
            }
            glow(shape.outline, shape.lineW, shape.lineC, true);
        }
        if (turn.angle == 0 || meters >= 220.0f) {
            return;
        }
        signs(turn, meters, color, clamp((220.0f - meters) / 90.0f, 0.0f, 1.0f));
    }

    private float[] at(float d) {
        if (d <= this.bendAt || this.bendAngle == 0.0f) {
            return new float[]{0.0f, d, 0.0f};
        }
        float arc = this.bendR * Math.abs(this.bendAngle);
        float sign = Math.signum(this.bendAngle);
        float theta = Math.min(d - this.bendAt, arc) / this.bendR;
        float x = (1.0f - ((float) Math.cos(theta))) * this.bendR * sign;
        float z = this.bendAt + (this.bendR * ((float) Math.sin(theta)));
        float heading = sign * theta;
        float extra = (d - this.bendAt) - arc;
        if (extra > 0.0f) {
            x += ((float) Math.sin(heading)) * extra;
            z += ((float) Math.cos(heading)) * extra;
        }
        return new float[]{x, z, heading};
    }

    private void edge(int color, float maxLen, float side) {
        ArrayList<float[]> pts = new ArrayList<>();
        for (float d = NEAR; d <= maxLen; d += 0.35f) {
            float[] p = at(d);
            float x = p[0] + (((float) Math.cos(p[2])) * side);
            float z = p[1] - (((float) Math.sin(p[2])) * side);
            if (z < 1.2f) {
                flush(pts, color);
            } else {
                pts.add(new float[]{px(x, z), py(0.0f, z), clamp((maxLen - d) / 6.0f, 0.0f, 1.0f)});
            }
        }
        flush(pts, color);
    }

    private void flush(List<float[]> list, int color) {
        for (int i = 0; i + 1 < list.size(); i += 4) {
            int n = Math.min(5, list.size() - i);
            float[] poly = new float[n * 2];
            for (int j = 0; j < n; j++) {
                poly[j * 2] = list.get(i + j)[0];
                poly[(j * 2) + 1] = list.get(i + j)[1];
            }
            glow(poly, 0.006f * this.h, fade(color, list.get(i)[2] * 0.75f), false);
        }
        list.clear();
    }

    private Shape chevron(float d, int color, float alpha) {
        if (alpha < 0.03f) {
            return null;
        }
        float[] p = at(d);
        float sin = (float) Math.sin(p[2]);
        float cos = (float) Math.cos(p[2]);
        int n = CH_U.length;
        float[] top = new float[n * 2];
        float[] bot = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float x = p[0] + (CH_U[i] * sin) + (CH_V[i] * cos);
            float z = (p[1] + (CH_U[i] * cos)) - (CH_V[i] * sin);
            if (z < 0.7f) {
                return null;
            }
            top[i * 2] = px(x, z);
            top[(i * 2) + 1] = py(0.34f, z);
            bot[i * 2] = px(x, z);
            bot[(i * 2) + 1] = py(0.1f, z);
        }
        Shape shape = new Shape();
        shape.z = p[1];
        shape.parts = new float[n + 1][];
        shape.colors = new int[n + 1];
        for (int i = 0; i < n; i++) {
            int next = (i + 1) % n;
            shape.parts[i] = new float[]{
                    bot[i * 2], bot[(i * 2) + 1],
                    bot[next * 2], bot[(next * 2) + 1],
                    top[next * 2], top[(next * 2) + 1],
                    top[i * 2], top[(i * 2) + 1]
            };
            shape.colors[i] = fade(mix(color, -16777216, 0.55f), alpha);
        }
        shape.parts[n] = top;
        shape.colors[n] = fade(color, 0.85f * alpha);
        shape.outline = top;
        shape.lineW = Math.max(1.2f, (this.focal * 0.022f) / p[1]);
        shape.lineC = fade(mix(color, WHITE, 0.55f), alpha);
        return shape;
    }

    private void signs(Turn turn, float meters, int color, float alpha) {
        float z = this.bendAt + this.bendR + 1.2f;
        float scale = (NEAR * this.focal) / z;
        float sx = this.cx;
        float sy = py(0.4f, z) - (HALF * scale);
        int absAngle = Math.abs(turn.angle);
        int dir = turn.angle < 0 ? -1 : 1;
        int tint = meters < 60.0f ? AMBER : color;
        if (absAngle != 180) {
            double tilt = absAngle == 42 ? 40.0d : (absAngle == 135 ? -30.0d : 0.0d);
            double rad = Math.toRadians(tilt);
            float ux = dir * ((float) Math.cos(rad));
            float uy = -((float) Math.sin(rad));
            float shift = (this.anim * 0.32f) % 1.25f;
            float span = 3.75f;
            for (int i = 0; i < 3; i++) {
                float pos = ((i * 1.25f) + shift) - (0.25f * span);
                float t = ((0.25f * span) + pos) / span;
                float a = clamp(5.0f * t, 0.0f, 1.0f) * alpha * clamp((1.0f - t) * 4.0f, 0.0f, 1.0f);
                float[] poly = new float[12];
                for (int j = 0; j < 6; j++) {
                    float u = (CH_U[j] * 0.85f) + pos;
                    float v = CH_V[j] * 0.95f;
                    poly[j * 2] = (((u * ux) - (v * uy)) * scale) + sx;
                    poly[(j * 2) + 1] = (((u * uy) + (v * ux)) * scale) + sy;
                }
                this.pen.fill(poly, fade(tint, 0.8f * a));
                glow(poly, 0.05f * scale, fade(mix(tint, WHITE, 0.6f), a), true);
            }
        } else {
            hook(sx, sy, scale, alpha, tint);
        }
    }

    private void hook(float sx, float sy, float scale, float alpha, int color) {
        float[] pts = new float[32];
        pts[0] = (scale * 0.75f) + sx;
        pts[1] = scale + sy;
        for (int i = 0; i < 14; i++) {
            double a = (Math.PI * i) / 13.0d;
            pts[(i * 2) + 2] = (scale * 0.75f * ((float) Math.cos(a))) + sx;
            pts[(i * 2) + 3] = sy - (((float) Math.sin(a)) * (scale * 0.75f));
        }
        pts[30] = sx - (scale * 0.75f);
        pts[31] = (0.35f * scale) + sy;
        float pulse = 0.65f + (0.35f * ((float) Math.sin(this.anim * 1.1f)));
        glow(pts, 0.26f * scale, fade(color, alpha * pulse), false);
        this.pen.fill(new float[]{
                sx - (1.25f * scale), (0.3f * scale) + sy,
                sx - (0.25f * scale), (0.3f * scale) + sy,
                sx - (0.75f * scale), (1.05f * scale) + sy
        }, fade(color, pulse * alpha));
    }

    private void ring(int color) {
        for (int i = 0; i < 3; i++) {
            float r = (((this.anim * 0.25f) + (i * 0.7f)) % 2.1f) + 0.5f;
            float[] pts = new float[48];
            for (int j = 0; j < 24; j++) {
                double a = (Math.PI * 2.0d * j) / 24.0d;
                float z = Math.max(NEAR, this.bendAt + 1.0f + (((float) Math.sin(a)) * r));
                pts[j * 2] = px(((float) Math.cos(a)) * r, z);
                pts[(j * 2) + 1] = py(0.0f, z);
            }
            glow(pts, this.h * 0.007f, fade(color, 1.0f - (r / 2.6f)), true);
        }
    }

    private float margin() {
        return this.w > this.h ? this.w * 0.035f : this.w * 0.05f;
    }

    private void texts(HudFrame frame, float unit, boolean landscape) {
        float m = margin();
        float top = landscape ? 0.0f : this.h * 0.08f;
        float iconSize = 0.21f * unit;
        float distSize = unit * 0.2f;
        float distX = m;
        if (frame.hasIcon) {
            this.pen.icon(0, m, (0.045f * unit) + top, iconSize);
            distX = m + iconSize + (0.045f * unit);
        }
        int distColor = frame.stale ? -7697782 : (frame.meters < 60.0f ? AMBER : WHITE);
        this.pen.text(frame.distance, distX, (0.22f * unit) + top, distSize, -1, distColor, true);
        String road = frame.stale ? "안내 갱신 대기 중" : frame.road;
        float roadY = top + (0.355f * unit);
        if (road.isEmpty() && frame.hasRoadImage) {
            this.pen.label(0, m, roadY + (0.018f * unit), landscape ? this.w * 0.36f : this.w * 0.9f, unit * 0.09f, -1, frame.color);
        } else {
            this.pen.text(fit(road, landscape ? this.w * 0.34f : this.w * 0.9f, 0.08f * unit), m, roadY, unit * 0.08f, -1, frame.stale ? AMBER : frame.color, true);
        }
        if (!frame.next.isEmpty() && !frame.stale) {
            float nextIcon = unit * 0.135f;
            float nextY = top + (0.41f * unit);
            float nextW = this.pen.textWidth(frame.next, 0.1f * unit, true);
            float headW = frame.hasNextIcon ? nextIcon : this.pen.textWidth("다음", 0.065f * unit, false);
            box(m - (0.02f * unit), nextY - (0.012f * unit), nextW + m + headW + (0.05f * unit), nextY + nextIcon + (0.012f * unit));
            if (frame.hasNextIcon) {
                this.pen.icon(1, m, nextY, nextIcon);
            } else {
                this.pen.text("다음", m, nextY + (0.76f * nextIcon), unit * 0.065f, -1, fade(WHITE, 0.7f), false);
            }
            this.pen.text(frame.next, (0.035f * unit) + headW + m, nextY + (0.78f * nextIcon), unit * 0.1f, -1, fade(WHITE, 0.85f), true);
        }
        clock(frame, unit);
        place(frame, unit, this.pen.textWidth(frame.distance, distSize, true) + distX);
        camera(frame, unit);
        lanes(frame, unit);
        speed(frame, unit);
    }

    private void lanes(HudFrame frame, float unit) {
        if (frame.laneAspect > 0.0f && !frame.stale) {
            float leftBound = 0.05f * unit;
            float rightBound = this.w - (0.05f * unit);
            float bottom = this.h - (0.035f * unit);
            if (this.w > this.h) {
                if (frame.cam) {
                    leftBound = cameraRight(frame, unit) + (0.02f * unit);
                }
                if (frame.speedKmh >= 0) {
                    rightBound -= margin() + this.pen.textWidth(String.valueOf(frame.speedKmh), 0.31f * unit, true);
                }
            } else {
                bottom -= 0.46f * unit;
            }
            float halfMax = Math.min(this.cx - leftBound, rightBound - this.cx) - (0.03f * unit);
            float lh = unit * 0.19f;
            float lw = frame.laneAspect * lh;
            if (lw > 2.0f * halfMax) {
                lw = 2.0f * halfMax;
                lh = lw / frame.laneAspect;
            }
            float pad = unit * 0.03f;
            float distH = frame.laneDistance.isEmpty() ? 0.0f : 0.085f * unit;
            box((this.cx - (lw / 2.0f)) - pad, ((bottom - lh) - pad) - distH, this.cx + (lw / 2.0f) + pad, this.h > this.w ? pad + bottom : this.h);
            this.pen.lanes(this.cx - (lw / 2.0f), bottom - lh, lw, lh);
            if (distH > 0.0f) {
                this.pen.text(frame.laneDistance, this.cx, (bottom - lh) - (0.03f * unit), 0.075f * unit, 0, fade(WHITE, 0.9f), true);
            }
        }
    }

    private void place(HudFrame frame, float unit, float distRight) {
        if (!frame.place.isEmpty() || frame.hasPlaceImage) {
            float y = unit * 0.105f;
            float left = 0.03f * unit;
            float right = this.w - (0.03f * unit);
            if (this.w > this.h) {
                float clkSize = 0.09f * unit;
                left = (0.05f * unit) + distRight;
                right = ((((this.w - margin()) - this.pen.textWidth("00:00", clkSize, true)) - (0.3f * clkSize)) - this.pen.textWidth("현재", clkSize * 0.72f, false)) - (0.05f * unit);
            }
            float size = unit * 0.085f;
            float avail = right - left;
            while (size > 0.058f * unit && this.pen.textWidth(frame.place, size, true) > avail) {
                size -= 0.003f * unit;
            }
            if (!frame.place.isEmpty() && this.pen.textWidth(frame.place, size, true) > avail) {
                int len = frame.place.length();
                int split = (len + 1) / 2;
                for (int i = 1; i < len; i++) {
                    if (frame.place.charAt(i) == ' ' && Math.abs(i - (len / 2)) < Math.abs(split - (len / 2)) + 3) {
                        split = i;
                        break;
                    }
                }
                String line1 = frame.place.substring(0, split).trim();
                String line2 = frame.place.substring(split).trim();
                float s2 = unit * 0.078f;
                while (s2 > 0.058f * unit && Math.max(this.pen.textWidth(line1, s2, true), this.pen.textWidth(line2, s2, true)) > avail) {
                    s2 -= 0.003f * unit;
                }
                this.pen.text(fit(line1, avail, s2), (left + right) / 2.0f, y - (0.01f * unit), s2, 0, WHITE, true);
                this.pen.text(fit(line2, avail, s2), (left + right) / 2.0f, (1.15f * s2) + y, s2, 0, WHITE, true);
                return;
            }
            float halfW = (frame.place.isEmpty() ? 0.8f * avail : this.pen.textWidth(frame.place, size, true)) / 2.0f;
            float x = clamp(this.w / 2.0f, left + halfW, Math.max(left + halfW, right - halfW));
            if (frame.place.isEmpty()) {
                this.pen.label(1, x, (0.015f * unit) + y, 2.0f * halfW, 0.095f * unit, 0, WHITE);
            } else {
                this.pen.text(frame.place, x, y, size, 0, WHITE, true);
            }
        }
    }

    private void clock(HudFrame frame, float unit) {
        float x = this.w - margin();
        float top = this.w > this.h ? 0.0f : this.h * 0.08f;
        label("현재", frame.clock, x, top + (0.115f * unit), unit * 0.09f, frame.color);
        if (frame.active) {
            if (!frame.eta.isEmpty()) {
                label("도착", hhmm(frame.eta), x, top + (0.215f * unit), unit * 0.09f, frame.color);
            }
            this.pen.text(join(frame.remain, frame.duration), x, top + (0.3f * unit), unit * 0.068f, 1, fade(WHITE, 0.8f), false);
        }
    }

    private void label(String prefix, String value, float x, float y, float size, int color) {
        if (!value.isEmpty()) {
            this.pen.text(value, x, y, size, 1, WHITE, true);
            this.pen.text(prefix, (x - this.pen.textWidth(value, size, true)) - (0.3f * size), y, size * 0.72f, 1, color, false);
        }
    }

    private static String hhmm(String s) {
        return s.replaceAll("[^0-9:]", "");
    }

    private void speed(HudFrame frame, float unit) {
        if (frame.speedKmh >= 0) {
            String val = String.valueOf(frame.speedKmh);
            float x = this.w - margin();
            float size = unit * 0.31f;
            float y = this.h - (0.125f * unit);
            box((x - this.pen.textWidth(val, size, true)) - (0.03f * unit), y - (0.78f * size), this.w, this.h);
            this.pen.text(val, x, y, size, 1, frame.over ? ALERT : WHITE, true);
            this.pen.text("km/h", x, this.h - (0.04f * unit), 0.07f * unit, 1, frame.color, true);
        }
    }

    private String camText(HudFrame frame) {
        if (frame.camMeters < 0.0f) {
            return "";
        }
        return frame.camMeters >= 1000.0f
                ? (Math.round(frame.camMeters / 100.0f) / 10.0f) + "km"
                : Math.round(frame.camMeters) + "m";
    }

    private float cameraRight(HudFrame frame, float unit) {
        return margin() + (0.315f * unit) + Math.max(
                this.pen.textWidth("000m", 0.125f * unit, true),
                this.pen.textWidth(frame.camKind, 0.075f * unit, true)
        );
    }

    private void camera(HudFrame frame, float unit) {
        if (frame.cam) {
            float r = unit * 0.135f;
            float cx = margin() + r;
            float cy = (this.h - r) - (0.045f * unit);
            float tx = cx + r + (0.045f * unit);
            box(0.0f, (cy - r) - (0.03f * unit), cameraRight(frame, unit) + (0.02f * unit), this.h);
            float pulse = frame.over ? 0.6f + (0.4f * ((float) Math.sin(((((double) this.clock) * Math.PI) * 2.0d) / 1.3d))) : 1.0f;
            float[] circ = circle(cx, cy, r);
            if (frame.over) {
                this.pen.fill(circ, fade(RED, 0.45f * pulse));
            }
            this.pen.line(circ, 0.032f * unit, fade(RED, pulse), true);
            String limitStr = frame.camLimit > 0 ? String.valueOf(frame.camLimit) : "!";
            float limitSize = unit * (limitStr.length() > 2 ? 0.115f : 0.15f);
            this.pen.text(limitStr, cx, (0.36f * limitSize) + cy, limitSize, 0, WHITE, true);
            this.pen.text(camText(frame), tx, cy + (0.025f * unit), unit * 0.125f, -1, frame.over ? ALERT : WHITE, true);
            if (frame.camKind.isEmpty()) {
                if (frame.hasCamLabel) {
                    this.pen.label(2, tx, cy + (0.13f * unit), unit * 0.32f, unit * 0.08f, -1, AMBER);
                }
                return;
            }
            this.pen.text(frame.camKind, tx, cy + (0.12f * unit), unit * 0.075f, -1, AMBER, true);
        }
    }

    private static float[] circle(float cx, float cy, float r) {
        float[] pts = new float[72];
        for (int i = 0; i < 36; i++) {
            double a = (Math.PI * 2.0d * i) / 36.0d;
            pts[i * 2] = (((float) Math.cos(a)) * r) + cx;
            pts[(i * 2) + 1] = (((float) Math.sin(a)) * r) + cy;
        }
        return pts;
    }

    private void box(float l, float t, float r, float b) {
        this.pen.fill(new float[]{l, t, r, t, r, b, l, b}, -436207616);
    }

    private String fit(String s, float maxW, float size) {
        if (this.pen.textWidth(s, size, true) > maxW) {
            while (s.length() > 1 && this.pen.textWidth(s + "…", size, true) > maxW) {
                s = s.substring(0, s.length() - 1);
            }
            return s + "…";
        }
        return s;
    }

    private static String join(String a, String b) {
        if (a.isEmpty()) {
            return b;
        }
        return b.isEmpty() ? a : a + " · " + b;
    }

    private float px(float x, float z) {
        return this.cx + ((this.focal * x) / z);
    }

    private float py(float y, float z) {
        return this.hy + ((this.focal * (CAM - y)) / z);
    }

    private void glow(float[] pts, float w, int color, boolean closed) {
        this.pen.line(pts, 4.5f * w, fade(color, 0.12f), closed);
        this.pen.line(pts, 2.3f * w, fade(color, 0.28f), closed);
        this.pen.line(pts, w, color, closed);
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    static int fade(int color, float factor) {
        return (((int) ((color >>> 24) * clamp(factor, 0.0f, 1.0f))) << 24) | (16777215 & color);
    }

    static int mix(int a, int b, float t) {
        return (((int) ((((a >> 16) & 255) * (1.0f - t)) + (((b >> 16) & 255) * t))) << 16)
                | (-16777216)
                | (((int) ((((a >> 8) & 255) * (1.0f - t)) + (((b >> 8) & 255) * t))) << 8)
                | ((int) (((a & 255) * (1.0f - t)) + ((b & 255) * t)));
    }
}
