package com.neonhud.navi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PanelReader {
    public static final int CYAN = -15080449;
    public static final int GREEN = -12721301;
    public static final int PINK = -41036;
    private final int h;
    private final int[] p;
    private final int unit;
    private final int w;

    public static final class Camera {
        public int[] dist;
        public int[] label;
        public int limit;
        public int[] sign;
        public int distanceM = -1;
        public String distance = "";
    }

    public static final class Lanes {
        public int[] box;
        public String distance = "";
        public int height;
        public int[] pixels;
        public int width;
    }

    public static final class Panel {
        public int[] box;
        public int color;
        public int[] icon;
        public Panel next;
        public boolean picture;
        public int[] road;
        public int distanceM = -1;
        public String distance = "";
        public IconClassifier.Result turn = new IconClassifier.Result();
    }

    private PanelReader(int[] pixels, int w, int h) {
        this.p = pixels;
        this.w = w;
        this.h = h;
        this.unit = Math.min(w, h);
    }

    public static Panel read(int[] pixels, int w, int h) {
        PanelReader reader = new PanelReader(pixels, w, h);
        Panel fallback = null;
        for (int[] box : reader.findPanels()) {
            Panel panel = reader.readPanel(box);
            if (panel != null) {
                if (panel.distanceM < 0) {
                    if (fallback == null && panel.turn.turn != Turn.UNKNOWN) {
                        fallback = panel;
                    }
                } else {
                    panel.next = reader.readNext(box);
                    return panel;
                }
            }
        }
        return fallback;
    }

    private static boolean laneColor(int c) {
        int r = (c >> 16) & 255;
        int g = (c >> 8) & 255;
        int b = c & 255;
        return Math.abs(r - 29) <= 6 && Math.abs(g - 36) <= 6 && Math.abs(b - 43) <= 7 && b - r >= 7;
    }

    public static Lanes readLanes(int[] pixels, int w, int h) {
        return new PanelReader(pixels, w, h).lanes();
    }

    private Lanes lanes() {
        int step = Math.max(1, this.unit / 300);
        int topY = (int) (((double) this.h) * 0.7d);
        int gw = this.w / step;
        int gh = (this.h - topY) / step;
        boolean[] mask = new boolean[gw * gh];
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                mask[(y * gw) + x] = laneColor(this.p[(((y * step) + topY) * this.w) + (x * step)]);
            }
        }
        Lanes best = null;
        for (int[] comp : components(mask, gw, gh)) {
            int bw = ((comp[2] - comp[0]) + 1) * step;
            int bh = ((comp[3] - comp[1]) + 1) * step;
            double cx = (((double) (comp[0] + comp[2])) / 2.0d) / ((double) gw);
            if (bh >= ((double) this.unit) * 0.045d && bh <= ((double) this.unit) * 0.18d
                    && bw >= ((double) bh) * 0.6d && bw <= ((double) this.unit) * 0.95d
                    && cx >= 0.15d && cx <= 0.9d
                    && comp[4] >= 0.45d * ((double) ((comp[2] - comp[0]) + 1)) * ((double) ((comp[3] - comp[1]) + 1))) {
                Lanes cand = laneImage(mask, gw, comp, step, topY);
                if (cand != null && (best == null || cand.box[1] > best.box[1])) {
                    best = cand;
                }
            }
        }
        if (best != null) {
            best.distance = laneDistance(best.box);
        }
        return best;
    }

    private Lanes laneImage(boolean[] mask, int gw, int[] comp, int step, int topY) {
        int bw = ((comp[2] - comp[0]) + 1) * step;
        int bh = ((comp[3] - comp[1]) + 1) * step;
        int ox = comp[0] * step;
        int oy = topY + (comp[1] * step);
        int pad = Math.max(step, bh / 25);
        int maxX = -1;
        int maxY = -1;
        int bright = 0;
        int[] out = new int[bw * bh];
        int minY = bh;
        int minX = bw;
        for (int gx = comp[0]; gx <= comp[2]; gx++) {
            int gyStart = -1;
            int gyEnd = -1;
            for (int gy = comp[1]; gy <= comp[3]; gy++) {
                if (mask[(gy * gw) + gx]) {
                    if (gyStart < 0) {
                        gyStart = gy;
                    }
                    gyEnd = gy;
                }
            }
            if (gyStart >= 0) {
                for (int px = gx * step; px < (gx + 1) * step; px++) {
                    if (px - ox >= pad && (ox + bw) - px > pad) {
                        for (int py = (gyStart * step) + topY + pad; py < (((gyEnd + 1) * step) + topY) - pad; py++) {
                            int lp = lanePixel(this.p[(this.w * py) + px]);
                            if (lp != 0) {
                                int lx = px - ox;
                                int ly = py - oy;
                                out[(ly * bw) + lx] = lp;
                                if ((lp >>> 24) >= 110) {
                                    if (Math.max((lp >> 16) & 255, Math.max((lp >> 8) & 255, lp & 255)) > 200) {
                                        bright++;
                                    }
                                    minX = Math.min(minX, lx);
                                    maxX = Math.max(maxX, lx);
                                    minY = Math.min(minY, ly);
                                    maxY = Math.max(maxY, ly);
                                }
                            }
                        }
                    }
                }
            }
        }
        if (maxX < 0 || bright < ((double) (bh * bh)) * 0.03d || maxY - minY < ((double) bh) * 0.4d) {
            return null;
        }
        Lanes lanes = new Lanes();
        lanes.box = new int[]{ox, oy, ox + bw, oy + bh};
        lanes.width = (maxX - minX) + 1;
        lanes.height = (maxY - minY) + 1;
        lanes.pixels = new int[lanes.width * lanes.height];
        for (int y = 0; y < lanes.height; y++) {
            System.arraycopy(out, ((y + minY) * bw) + minX, lanes.pixels, lanes.width * y, lanes.width);
        }
        return lanes;
    }

    private static int lanePixel(int c) {
        int a = Math.max(0, Math.min(255, ((Math.max((c >> 16) & 255, Math.max((c >> 8) & 255, c & 255)) - 58) * 255) / 40));
        if (a == 0) {
            return 0;
        }
        int gc = guideColor(c);
        if (gc != 0) {
            return (gc & 16777215) | (a << 24);
        }
        float w = white(c);
        return ((int) ((w * 143.0f) + 112.0f)) | (a << 24) | (((int) (86.0f + (169.0f * w))) << 16) | (((int) (98.0f + (157.0f * w))) << 8);
    }

    private String laneDistance(int[] box) {
        int bh = box[3] - box[1];
        int bw = box[2] - box[0];
        int rx = box[0] + (bw / 3);
        int ry = Math.max(0, box[1] - ((int) (((double) bh) * 1.5d)));
        int rw = Math.min(this.w - rx, (bw - (bw / 3)) + (bh * 3));
        int rh = Math.min(this.h, box[3]) - ry;
        if (rw <= 0 || rh <= 0) {
            return "";
        }
        boolean[] mask = new boolean[rw * rh];
        for (int y = 0; y < rh; y++) {
            for (int x = 0; x < rw; x++) {
                if (x + rx >= box[2] || y + ry < box[1]) {
                    int c = this.p[((y + ry) * this.w) + x + rx];
                    mask[(y * rw) + x] = Math.min((c >> 16) & 255, Math.min((c >> 8) & 255, c & 255)) >= 215;
                }
            }
        }
        List<int[]> comps = components(mask, rw, rh);
        Collections.sort(comps, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return a[0] - b[0];
            }
        });
        for (int i = 0; i < comps.size(); i++) {
            int[] first = comps.get(i);
            int ch = (first[3] - first[1]) + 1;
            if (ch >= ((double) bh) * 0.18d && ch <= bh) {
                boolean[] lineMask = new boolean[mask.length];
                int maxRight = first[2];
                int minTop = first[1];
                int maxBot = first[3];
                for (int j = i; j < comps.size(); j++) {
                    int[] next = comps.get(j);
                    if (next[0] - maxRight > ((double) ch) * 0.45d) {
                        break;
                    }
                    if (Math.abs(next[3] - first[3]) <= Math.max(2.0d, ((double) ch) * 0.12d)
                            && (next[3] - next[1]) + 1 <= ((double) ch) * 1.2d) {
                        for (int y = next[1]; y <= next[3]; y++) {
                            for (int x = next[0]; x <= next[2]; x++) {
                                if (mask[(y * rw) + x]) {
                                    lineMask[(y * rw) + x] = true;
                                }
                            }
                        }
                        maxRight = Math.max(maxRight, next[2]);
                        minTop = Math.min(minTop, next[1]);
                        maxBot = Math.max(maxBot, next[3]);
                    }
                }
                Panel panel = new Panel();
                readDistance(panel, lineMask, rw, 0, new int[]{minTop, maxBot + 1});
                if (panel.distanceM >= 0) {
                    return panel.distance;
                }
            }
        }
        return "";
    }

    private static int guideColor(int c) {
        int r = (c >> 16) & 255;
        int g = (c >> 8) & 255;
        int b = c & 255;
        if (r > 170 && r - g > 65 && b - g > 20 && b > 110) {
            return PINK;
        }
        if (g > 130 && b > 130 && g - r > 70 && b - r > 80 && g > ((double) b) * 0.72d) {
            return CYAN;
        }
        if (g <= 140 || g - r <= 70 || g - b <= 50) {
            return 0;
        }
        return GREEN;
    }

    public static int roadColor(int[] pixels, int w, int h, Panel panel, Lanes lanes) {
        if (lanes != null) {
            int pinkCount = 0;
            int greenCount = 0;
            for (int c : lanes.pixels) {
                if ((c >>> 24) > 200) {
                    if ((16777215 & c) == (PINK & 16777215)) {
                        pinkCount++;
                    } else if ((16777215 & c) == (GREEN & 16777215)) {
                        greenCount++;
                    }
                }
            }
            if (pinkCount > ((double) (lanes.height * lanes.height)) * 0.04d) {
                return PINK;
            }
            if (greenCount > ((double) (lanes.height * lanes.height)) * 0.04d) {
                return GREEN;
            }
        }
        int step = Math.max(1, Math.min(w, h) / 200);
        int total = 0;
        int pink = 0;
        int cyan = 0;
        int startY = panel.box[3];
        int endY = h;
        if (w <= h) {
            endY = Math.min(h, (panel.box[2] - panel.box[0]) + startY);
        }
        for (int y = startY; y < endY; y += step) {
            for (int x = panel.box[0]; x < panel.box[2]; x += step) {
                int gc = guideColor(pixels[(y * w) + x]);
                total++;
                if (gc == PINK) {
                    pink++;
                } else if (gc == CYAN) {
                    cyan++;
                }
            }
        }
        if (pink > ((double) total) * 0.03d && pink > cyan) {
            return PINK;
        }
        if (cyan > ((double) total) * 0.03d) {
            return CYAN;
        }
        return 0;
    }

    private static boolean tollBlue(int c) {
        int b = c & 255;
        return b > 180 && b - ((c >> 16) & 255) > 130 && b - ((c >> 8) & 255) > 70;
    }

    public static Lanes readToll(int[] pixels, int w, int h) {
        return new PanelReader(pixels, w, h).toll();
    }

    private Lanes toll() {
        int step = Math.max(1, this.unit / 300);
        int topY = (int) (((double) this.h) * 0.72d);
        int gw = this.w / step;
        int gh = (this.h - topY) / step;
        boolean[] mask = new boolean[gw * gh];
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                mask[(y * gw) + x] = tollBlue(this.p[(((y * step) + topY) * this.w) + (x * step)]);
            }
        }
        int[] merged = null;
        for (int[] comp : components(mask, gw, gh)) {
            int cw = (comp[2] - comp[0]) + 1;
            int ch = (comp[3] - comp[1]) + 1;
            int whites = 0;
            if (ch * step >= ((double) this.unit) * 0.06d && ch * step <= ((double) this.unit) * 0.16d
                    && cw >= ((double) ch) * 0.5d && cw <= ch * 6
                    && comp[4] >= 0.6d * ((double) cw) * ((double) ch)) {
                for (int y = comp[1]; y <= comp[3]; y++) {
                    for (int x = comp[0]; x <= comp[2]; x++) {
                        if (white(this.p[(((y * step) + topY) * this.w) + (x * step)]) > 0.5d) {
                            whites++;
                        }
                    }
                }
                if (whites >= ((double) (cw * ch)) * 0.03d) {
                    if (merged == null) {
                        merged = comp.clone();
                    } else if (Math.abs(comp[1] - merged[1]) < ((double) ch) * 0.25d
                            && Math.abs(comp[3] - merged[3]) < ((double) ch) * 0.25d) {
                        merged[0] = Math.min(merged[0], comp[0]);
                        merged[1] = Math.min(merged[1], comp[1]);
                        merged[2] = Math.max(merged[2], comp[2]);
                        merged[3] = Math.max(merged[3], comp[3]);
                    }
                }
            }
        }
        if (merged == null) {
            return null;
        }
        Lanes lanes = new Lanes();
        lanes.box = new int[]{
                merged[0] * step,
                (merged[1] * step) + topY,
                (merged[2] + 1) * step,
                Math.min(this.h, ((merged[3] + 1) * step) + topY)
        };
        lanes.width = lanes.box[2] - lanes.box[0];
        lanes.height = lanes.box[3] - lanes.box[1];
        lanes.pixels = new int[lanes.width * lanes.height];
        for (int y = 0; y < lanes.height; y++) {
            for (int x = 0; x < lanes.width; x++) {
                int c = this.p[((lanes.box[1] + y) * this.w) + x + lanes.box[0]];
                float wv = white(c);
                int minRgb = Math.min((c >> 16) & 255, Math.min((c >> 8) & 255, c & 255));
                if (wv > 0.05f || tollBlue(c)) {
                    lanes.pixels[(lanes.width * y) + x] = ((int) ((wv * 20.0f) + 235.0f))
                            | (-16777216)
                            | (((int) (255.0f * wv)) << 16)
                            | (((int) (92.0f + (163.0f * wv))) << 8);
                } else if (minRgb > 105 && y > ((double) lanes.height) * 0.3d && y < ((double) lanes.height) * 0.7d) {
                    lanes.pixels[(lanes.width * y) + x] = -8550250;
                }
            }
        }
        lanes.distance = laneDistance(lanes.box);
        return lanes;
    }

    private static boolean camYellow(int c) {
        int r = (c >> 16) & 255;
        int g = (c >> 8) & 255;
        return r > 180 && g > 140 && Math.min(r, g) - (c & 255) > 60 && r - g < 90;
    }

    private static boolean camRed(int c) {
        int r = (c >> 16) & 255;
        return r > 170 && r - ((c >> 8) & 255) > 65 && r - (c & 255) > 65;
    }

    public static Camera readCamera(int[] pixels, int w, int h) {
        return new PanelReader(pixels, w, h).camera();
    }

    private Camera camera() {
        int step = Math.max(1, this.unit / 300);
        int startX = (int) ((this.w > this.h ? 0.6d : 0.5d) * ((double) this.w));
        int gw = (this.w - startX) / step;
        int gh = this.h / step;
        boolean[] mask = new boolean[gw * gh];
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                mask[(y * gw) + x] = camYellow(this.p[(y * step * this.w) + startX + (x * step)]);
            }
        }
        for (int[] comp : components(mask, gw, gh)) {
            int bw = ((comp[2] - comp[0]) + 1) * step;
            int bh = ((comp[3] - comp[1]) + 1) * step;
            int bx = startX + (comp[0] * step);
            int by = comp[1] * step;
            if (bw >= ((double) this.unit) * 0.1d && bw <= ((double) this.unit) * 0.35d
                    && bh >= ((double) this.unit) * 0.04d && bh <= ((double) this.unit) * 0.16d
                    && bw >= ((double) bh) * 1.3d
                    && comp[4] >= ((double) ((comp[3] - comp[1]) + 1)) * 0.5d * ((double) ((comp[2] - comp[0]) + 1))) {
                int redBot = -1;
                int redTop = -1;
                for (int y = by - 1; y > Math.max(0, by - (bh * 2)); y--) {
                    int reds = 0;
                    for (int x = bx; x < bx + bw; x += 2) {
                        if (camRed(this.p[(this.w * y) + x])) {
                            reds++;
                        }
                    }
                    boolean isRedRow = ((double) reds) > ((double) (bw / 2)) * 0.3d;
                    if (isRedRow && redBot < 0) {
                        redBot = y + 1;
                    }
                    if (!isRedRow) {
                        if (redBot >= 0 || by - y > ((double) bh) * 0.25d) {
                            break;
                        }
                    } else {
                        redTop = y;
                    }
                }
                if (redBot >= 0 && redBot - redTop >= ((double) bh) * 0.45d) {
                    Camera cam = new Camera();
                    cam.label = new int[]{bx, by, bx + bw, by + bh};
                    cam.dist = new int[]{bx, redTop, bx + bw, redBot};
                    cam.sign = new int[]{bx, Math.max(0, redTop - bw), bx + bw, redTop};
                    int dh = redBot - redTop;
                    boolean[] distMask = new boolean[bw * dh];
                    for (int y = 0; y < dh; y++) {
                        for (int x = bw / 20; x < bw - (bw / 20); x++) {
                            distMask[(y * bw) + x] = ((double) white(this.p[(((y + redTop) * this.w) + x) + bx])) > 0.6d;
                        }
                    }
                    int[] bestLine = null;
                    for (int[] ln : lines(distMask, bw, dh, 0)) {
                        if (bestLine == null || ln[1] - ln[0] > bestLine[1] - bestLine[0]) {
                            bestLine = ln;
                        }
                    }
                    if (bestLine != null) {
                        Panel panel = new Panel();
                        readDistance(panel, distMask, bw, 0, bestLine);
                        cam.distanceM = panel.distanceM;
                        cam.distance = panel.distance;
                    }
                    cam.limit = limit(cam.sign);
                    return cam;
                }
            }
        }
        return null;
    }

    private int limit(int[] signBox) {
        int sw = signBox[2] - signBox[0];
        int sh = signBox[3] - signBox[1];
        if (sw <= 0 || sh <= 0) {
            return 0;
        }
        double cx = ((double) sw) / 2.0d;
        double cy = ((double) sh) - (((double) sw) * 0.41d);
        double rad = 0.39d * ((double) sw);
        boolean[] mask = new boolean[sw * sh];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                int c = this.p[((signBox[1] + y) * this.w) + x + signBox[0]];
                mask[(y * sw) + x] = Math.hypot(((double) x) - cx, ((double) y) - cy) < rad
                        && Math.max((c >> 16) & 255, Math.max((c >> 8) & 255, c & 255)) < 130;
            }
        }
        List<int[]> comps = components(mask, sw, sh);
        Collections.sort(comps, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return a[0] - b[0];
            }
        });
        int val = 0;
        int count = 0;
        for (int[] comp : comps) {
            if (comp[3] - comp[1] >= ((double) sw) * 0.2d) {
                int d = digit(mask, sw, comp);
                if (d < 0 || d > 9) {
                    return 0;
                }
                val = (val * 10) + d;
                count++;
            }
        }
        if (count < 2 || count > 3 || val % 10 != 0 || val < 20 || val > 120) {
            return 0;
        }
        return val;
    }

    public static boolean redAlert(int[] pixels, int w, int h) {
        int step = Math.max(1, Math.min(w, h) / 60);
        int red = 0;
        int total = 0;
        for (int y = h / 10; y < (h * 9) / 10; y += step) {
            for (int x = w / 10; x < w; x += step) {
                int c = pixels[(y * w) + x];
                int r = (c >> 16) & 255;
                int g = (c >> 8) & 255;
                int b = c & 255;
                total++;
                if (r > 90 && r - g > 40 && r - b > 40) {
                    red++;
                }
            }
        }
        return ((double) red) > ((double) total) * 0.4d;
    }

    public static boolean endButton(int[] pixels, int w, int h) {
        int total = 0;
        int step = Math.max(1, Math.min(w, h) / 300);
        int startY = (int) ((w > h ? 0.92d : 0.94d) * ((double) h));
        double endY = (w > h ? 0.985d : 0.97d) * ((double) h);
        int blues = 0;
        for (int y = startY; y < endY; y += step) {
            for (int x = (int) (((double) w) * 0.1d); x < ((double) w) * 0.38d; x += step) {
                total++;
                if (tollBlue(pixels[(y * w) + x])) {
                    blues++;
                }
            }
        }
        return ((double) blues) > ((double) total) * 0.7d;
    }

    public static int[] placeBox(int[] pixels, int w, int h) {
        if (w <= h) {
            return null;
        }
        int x0 = (int) (((double) w) * 0.5d);
        int x1 = (int) (((double) w) * 0.93d);
        int y1 = (int) (((double) h) * 0.985d);
        int dark = 0;
        int total = 0;
        int maxX = 0;
        int maxY = 0;
        int minY = h;
        int minX = w;
        for (int y = (int) (((double) h) * 0.905d); y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int c = pixels[(y * w) + x];
                int r = (c >> 16) & 255;
                int g = (c >> 8) & 255;
                int b = c & 255;
                int hi = Math.max(r, Math.max(g, b));
                int lo = Math.min(r, Math.min(g, b));
                total++;
                if (hi < 50 && hi - lo < 26) {
                    dark++;
                }
                if (lo > 150) {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        if (dark < ((double) total) * 0.6d || maxX - minX < ((double) h) * 0.05d || maxY - minY < ((double) h) * 0.02d) {
            return null;
        }
        return new int[]{minX, minY, maxX + 1, maxY + 1};
    }

    private static boolean panelColor(int c) {
        int r = (c >> 16) & 255;
        int g = (c >> 8) & 255;
        int b = c & 255;
        return (b > 100 && b - r > 70 && b - g > 40) || (g > 80 && g - r > 50 && g - b > 20);
    }

    private List<int[]> findPanels() {
        int step = Math.max(1, this.unit / CastServer.HEIGHT);
        int gw = ((int) ((this.w > this.h ? 0.55d : 0.95d) * ((double) this.w))) / step;
        int gh = ((int) ((this.w > this.h ? 0.6d : 0.4d) * ((double) this.h))) / step;
        HashMap<Integer, Integer> hist = new HashMap<>();
        int[] grid = new int[gw * gh];
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                int c = this.p[(y * step * this.w) + (x * step)];
                if (panelColor(c)) {
                    int bucket = ((((c >> 18) & 63) << 12) | (((c >> 10) & 63) << 6) | ((c >> 2) & 63)) + 1;
                    grid[(y * gw) + x] = c | (-16777216);
                    Integer prev = hist.get(bucket);
                    hist.put(bucket, prev == null ? 1 : prev + 1);
                }
            }
        }
        ArrayList<Map.Entry<Integer, Integer>> sorted = new ArrayList<>(hist.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<Integer, Integer>>() {
            @Override
            public int compare(Map.Entry<Integer, Integer> a, Map.Entry<Integer, Integer> b) {
                return b.getValue() - a.getValue();
            }
        });
        ArrayList<int[]> results = new ArrayList<>();
        for (int i = 0; i < Math.min(6, sorted.size()); i++) {
            int bucket = sorted.get(i).getKey() - 1;
            int r = (((bucket >> 12) & 63) * 4) + 2;
            int g = (((bucket >> 6) & 63) * 4) + 2;
            int b = ((bucket & 63) * 4) + 2;
            boolean[] mask = new boolean[grid.length];
            for (int j = 0; j < grid.length; j++) {
                int c = grid[j];
                mask[j] = c != 0 && (Math.abs((c & 255) - b) + Math.abs(((c >> 16) & 255) - r) + Math.abs(((c >> 8) & 255) - g)) < 30;
            }
            for (int[] comp : components(mask, gw, gh)) {
                int bw = ((comp[2] - comp[0]) + 1) * step;
                int bh = ((comp[3] - comp[1]) + 1) * step;
                double fill = ((((double) comp[4]) * ((double) step)) * ((double) step)) / ((double) (bw * bh));
                boolean wideSlim = ((double) bh) >= ((double) this.unit) * 0.115d && ((double) bw) >= ((double) bh) * 4.2d;
                if (bw >= ((double) this.unit) * 0.25d && (bh >= ((double) this.unit) * 0.16d || wideSlim)
                        && bh <= ((double) this.unit) * 0.45d && fill >= 0.5d && bw >= ((double) bh) * 1.1d) {
                    int[] box = {
                            comp[0] * step,
                            comp[1] * step,
                            Math.min(this.w, (comp[2] + 1) * step),
                            Math.min(this.h, (comp[3] + 1) * step),
                            (-16777216) | (r << 16) | (g << 8) | b
                    };
                    boolean dup = false;
                    for (int[] prev : results) {
                        if ((Math.abs(prev[0] - box[0]) + Math.abs(prev[1] - box[1]) + Math.abs(prev[2] - box[2]) + Math.abs(prev[3] - box[3])) < ((double) this.unit) * 0.05d) {
                            dup = true;
                            break;
                        }
                    }
                    if (!dup) {
                        results.add(box);
                    }
                }
            }
        }
        Collections.sort(results, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return a[1] != b[1] ? a[1] - b[1] : a[0] - b[0];
            }
        });
        return results;
    }

    private Panel readNext(int[] box) {
        int bw = box[2] - box[0];
        int bh = box[3] - box[1];
        int step = Math.max(1, this.unit / CastServer.HEIGHT);
        int ox = Math.max(0, box[0] - (step * 2));
        int oy = box[3];
        int gw = bw / step;
        int gh = ((int) (((double) bh) * 0.75d)) / step;
        if ((gh * step) + oy >= this.h || (gw * step) + ox >= this.w) {
            return null;
        }
        HashMap<Integer, Integer> hist = new HashMap<>();
        int domColor = 0;
        int domCount = 0;
        for (int y = 0; y < gh / 2; y++) {
            for (int x = 0; x < gw; x++) {
                int c = this.p[(((y * step) + oy) * this.w) + ox + (x * step)];
                if (nextColor(c)) {
                    int q = 16316664 & c;
                    Integer prev = hist.get(q);
                    int cnt = prev == null ? 1 : prev + 1;
                    hist.put(q, cnt);
                    if (cnt > domCount) {
                        domCount = cnt;
                        domColor = q + 263172;
                    }
                }
            }
        }
        if (domCount < (gw * gh) / 40) {
            return null;
        }
        boolean[] mask = new boolean[gw * gh];
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                mask[(y * gw) + x] = diff(this.p[((((y * step) + oy) * this.w) + ox) + (x * step)], domColor) < 36;
            }
        }
        for (int[] comp : components(mask, gw, gh)) {
            int cw = ((comp[2] - comp[0]) + 1) * step;
            int ch = ((comp[3] - comp[1]) + 1) * step;
            if (cw >= ((double) bw) * 0.3d && cw <= ((double) bw) * 0.95d
                    && ch >= ((double) bh) * 0.28d
                    && comp[1] * step <= ((double) bh) * 0.12d
                    && comp[0] * step <= ((double) bw) * 0.12d) {
                Panel p2 = readPanel(new int[]{
                        (comp[0] * step) + ox,
                        (comp[1] * step) + oy,
                        ((comp[2] + 1) * step) + ox,
                        ((comp[3] + 1) * step) + oy,
                        (-16777216) | domColor
                });
                if (p2 != null && p2.distanceM >= 0) {
                    return p2;
                }
            }
        }
        int fw = (int) (((double) this.unit) * 0.36d);
        int fh = (int) (((double) this.unit) * 0.115d);
        if (box[0] + fw >= this.w || oy + fh >= this.h) {
            return null;
        }
        int hits = 0;
        int total = 0;
        for (int y = 0; y < fh; y += step) {
            for (int x = 0; x < fw; x += step) {
                total++;
                if (diff(this.p[((oy + y) * this.w) + box[0] + x], domColor) < 60) {
                    hits++;
                }
            }
        }
        if (hits >= ((double) total) * 0.55d) {
            Panel p2 = readPanel(new int[]{box[0], oy, box[0] + fw, oy + fh, (-16777216) | domColor});
            if (p2 != null && p2.distanceM >= 0) {
                return p2;
            }
        }
        return null;
    }

    private static boolean nextColor(int c) {
        int r = (c >> 16) & 255;
        int g = (c >> 8) & 255;
        int b = c & 255;
        return (b > 60 && b - r > 40 && b - g > 25) || (g > 45 && g - r > 25 && g - b > 10);
    }

    private static int diff(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255))
                + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255))
                + Math.abs((a & 255) - (b & 255));
    }

    private Panel readPanel(int[] box) {
        int pad = Math.max(2, this.unit / 120);
        int bgColor = box[4];
        int ox = box[0] + pad;
        int oy = box[1] + pad;
        int pw = (box[2] - box[0]) - (pad * 2);
        int ph = (box[3] - box[1]) - (pad * 2);
        if (pw < 40 || ph < 24) {
            return null;
        }
        boolean[] whiteMask = new boolean[pw * ph];
        boolean[] fgMask = new boolean[pw * ph];
        for (int y = 0; y < ph; y++) {
            for (int x = 0; x < pw; x++) {
                int c = this.p[((y + oy) * this.w) + x + ox];
                whiteMask[(y * pw) + x] = ((double) white(c)) > 0.5d;
                fgMask[(y * pw) + x] = whiteMask[(y * pw) + x] || diff(c, bgColor) > 80;
            }
        }
        int corner = (int) (((double) ph) * 0.12d);
        for (int y = 0; y < ph; y++) {
            for (int x = 0; x < corner; x++) {
                if (Math.min(y, (ph - 1) - y) + x < corner) {
                    whiteMask[(y * pw) + x] = false;
                    fgMask[(y * pw) + x] = false;
                    whiteMask[(((y * pw) + pw) - 1) - x] = false;
                    fgMask[(((y * pw) + pw) - 1) - x] = false;
                }
            }
        }
        boolean[] colHasFg = new boolean[pw];
        for (int x = 0; x < pw; x++) {
            int cnt = 0;
            for (int y = 0; y < ph; y++) {
                if (fgMask[(y * pw) + x]) {
                    cnt++;
                }
            }
            colHasFg[x] = cnt > ph / 60;
        }
        int firstFg = 0;
        while (firstFg < pw && !colHasFg[firstFg]) {
            firstFg++;
        }
        if (firstFg >= ((double) pw) * 0.4d) {
            return null;
        }
        ArrayList<int[]> gaps = new ArrayList<>();
        int gapStart = -1;
        for (int x = firstFg; x < pw; x++) {
            if (colHasFg[x]) {
                if (gapStart >= 0) {
                    if (x - gapStart >= Math.max(3.0d, ((double) ph) * 0.05d)
                            && gapStart - firstFg <= ((double) ph) * 1.1d
                            && gapStart - firstFg >= ((double) ph) * 0.12d) {
                        gaps.add(new int[]{gapStart, x});
                    }
                    gapStart = -1;
                }
            } else if (gapStart < 0) {
                gapStart = x;
            }
        }
        Collections.sort(gaps, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return (b[1] - b[0]) - (a[1] - a[0]);
            }
        });
        Panel fallback = null;
        for (int[] gap : gaps) {
            int[] rowSpan = rows(fgMask, pw, ph, firstFg, gap[0]);
            if (rowSpan != null && rowSpan[1] - rowSpan[0] >= ((double) ph) * 0.25d) {
                Panel p = new Panel();
                p.box = box;
                p.color = bgColor;
                p.icon = new int[]{ox + firstFg, rowSpan[0] + oy, gap[0] + ox, rowSpan[1] + oy};
                readText(p, whiteMask, pw, ph, gap[0], ox, oy);
                if (fallback == null || p.distanceM >= 0) {
                    readIcon(p);
                    if (p.distanceM >= 0) {
                        return p;
                    }
                    fallback = p;
                }
            }
        }
        return fallback;
    }

    private void readText(Panel panel, boolean[] mask, int pw, int ph, int startX, int ox, int oy) {
        for (int[] ln : lines(mask, pw, ph, startX)) {
            if (ln[1] - ln[0] >= ((double) ph) * 0.1d) {
                if (panel.distanceM < 0) {
                    int roadStart = readDistance(panel, mask, pw, startX, ln);
                    if (panel.distanceM >= 0) {
                        if (roadStart > 0) {
                            int maxX = roadStart;
                            for (int y = ln[0]; y < ln[1]; y++) {
                                for (int x = roadStart; x < pw; x++) {
                                    if (mask[(y * pw) + x]) {
                                        maxX = Math.max(maxX, x);
                                    }
                                }
                            }
                            panel.road = new int[]{(roadStart + ox) - 1, (ln[0] + oy) - 1, maxX + ox + 2, ln[1] + oy + 1};
                            return;
                        }
                    } else {
                        return;
                    }
                } else {
                    int maxX = 0;
                    int minX = pw;
                    for (int y = ln[0]; y < ln[1]; y++) {
                        for (int x = startX; x < pw; x++) {
                            if (mask[(y * pw) + x]) {
                                minX = Math.min(minX, x);
                                maxX = Math.max(maxX, x);
                            }
                        }
                    }
                    panel.road = new int[]{(minX + ox) - 1, (ln[0] + oy) - 1, maxX + ox + 2, ln[1] + oy + 1};
                    return;
                }
            }
        }
    }

    private void readIcon(Panel panel) {
        int[] ib = panel.icon;
        panel.turn = classifyIcon(ib);
        int iw = ib[2] - ib[0];
        int ih = ib[3] - ib[1];
        int darkCount = 0;
        boolean[] mask = new boolean[iw * ih];
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                int c = this.p[((ib[1] + y) * this.w) + x + ib[0]];
                mask[(y * iw) + x] = ((double) white(c)) > 0.5d;
                if (darker(c, panel.color) > 0.6f) {
                    darkCount++;
                }
            }
        }
        int[] mainComp = null;
        int compCount = 0;
        for (int[] comp : components(mask, iw, ih)) {
            if (comp[4] > ((double) (iw * ih)) * 0.01d) {
                compCount++;
            }
            if (comp[3] >= ((double) ih) * 0.85d && (mainComp == null || comp[4] > mainComp[4])) {
                mainComp = comp;
            }
        }
        panel.picture = ((double) darkCount) > ((double) (iw * ih)) * 0.06d || compCount > 1;
        if (panel.picture || panel.turn.turn == Turn.UNKNOWN) {
            panel.turn.turn = mainComp == null ? Turn.UNKNOWN : follow(mask, iw, ih, mainComp);
        }
    }

    private static Turn follow(boolean[] mask, int w, int h, int[] comp) {
        int[] dist = new int[mask.length];
        int[] queue = new int[mask.length];
        Arrays.fill(dist, -1);
        int qEnd = 0;
        double startXSum = 0.0d;
        double startY = comp[3];
        for (int x = comp[0]; x <= comp[2]; x++) {
            if (mask[(comp[3] * w) + x]) {
                int idx = (comp[3] * w) + x;
                dist[idx] = 0;
                queue[qEnd++] = idx;
                startXSum += x;
            }
        }
        if (qEnd == 0 || (qEnd > ((double) ((comp[2] - comp[0]) + 1)) * 0.55d && comp[2] - comp[0] > ((double) (comp[3] - comp[1])) * 0.4d)) {
            return Turn.UNKNOWN;
        }
        double startX = startXSum / ((double) qEnd);
        int qHead = 0;
        int maxDist = 0;
        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};
        while (qHead < qEnd) {
            int cur = queue[qHead++];
            int cx = cur % w;
            int cy = cur / w;
            int cd = dist[cur];
            maxDist = cd;
            for (int k = 0; k < 4; k++) {
                int nx = cx + dx[k];
                int ny = cy + dy[k];
                if (nx >= 0 && ny >= 0 && nx < w && ny < h) {
                    int nIdx = (ny * w) + nx;
                    if (mask[nIdx] && dist[nIdx] < 0) {
                        dist[nIdx] = cd + 1;
                        queue[qEnd++] = nIdx;
                    }
                }
            }
        }
        int tipCount = 0;
        double tipX = 0.0d;
        double tipY = 0.0d;
        for (int i = 0; i < qEnd; i++) {
            if (dist[queue[i]] >= ((double) maxDist) * 0.94d) {
                tipX += queue[i] % w;
                tipY += queue[i] / w;
                tipCount++;
            }
        }
        if (tipCount == 0) {
            return Turn.UNKNOWN;
        }
        double deg = Math.toDegrees(Math.atan2((tipX / tipCount) - startX, startY - (tipY / tipCount)));
        double abs = Math.abs(deg);
        if (abs < 13.0d) {
            return Turn.STRAIGHT;
        }
        if (abs < 52.0d) {
            return deg < 0.0d ? Turn.SLIGHT_LEFT : Turn.SLIGHT_RIGHT;
        }
        if (abs < 115.0d) {
            return deg < 0.0d ? Turn.LEFT : Turn.RIGHT;
        }
        return Turn.UNKNOWN;
    }

    static float darker(int c, int bg) {
        int bgSum = ((bg >> 16) & 255) + ((bg >> 8) & 255) + (bg & 255);
        int cSum = ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
        return Math.max(0.0f, Math.min(1.0f, ((bgSum - cSum) - 35) / 50.0f));
    }

    public static int[] hudIcon(int[] pixels, int w, Panel panel, int accent) {
        int[] ib = panel.icon;
        int iw = ib[2] - ib[0];
        int ih = ib[3] - ib[1];
        if (accent == 0) {
            accent = 16777215;
        }
        int[] out = new int[iw * ih];
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                int c = pixels[((ib[1] + y) * w) + x + ib[0]];
                float wv = white(c);
                float dv = panel.picture ? darker(c, panel.color) : 0.0f;
                if (!panel.picture || wv >= 0.4f || dv >= 0.4f || diff(c, panel.color) <= 90) {
                    int a = (int) (Math.max(wv, dv) * 255.0f);
                    if (panel.picture) {
                        out[(y * iw) + x] = (a << 24)
                                | (((int) (74.0f + ((((accent >> 16) & 255) - 74) * wv))) << 16)
                                | (((int) (94.0f + ((((accent >> 8) & 255) - 94) * wv))) << 8)
                                | ((int) ((wv * ((accent & 255) - 118)) + 118.0f));
                    } else {
                        out[(y * iw) + x] = (a << 24) | (16777215 & accent);
                    }
                } else {
                    out[(y * iw) + x] = c | (-16777216);
                }
            }
        }
        return out;
    }

    private IconClassifier.Result classifyIcon(int[] ib) {
        int iw = ib[2] - ib[0];
        int ih = ib[3] - ib[1];
        int[] buf = new int[(iw + 8) * (ih + 8)];
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                buf[((y + 4) * (iw + 8)) + x + 4] = (((int) (255.0f * white(this.p[(((ib[1] + y) * this.w) + x) + ib[0]]))) << 24) | 16777215;
            }
        }
        return IconClassifier.classify(buf, iw + 8, ih + 8);
    }

    static float white(int c) {
        return Math.max(0.0f, Math.min(1.0f, (Math.min((c >> 16) & 255, Math.min((c >> 8) & 255, c & 255)) - 130) / 90.0f));
    }

    private static int[] rows(boolean[] mask, int w, int h, int x0, int x1) {
        int last = -1;
        int first = -1;
        for (int y = 0; y < h; y++) {
            for (int x = x0; x < x1; x++) {
                if (mask[(y * w) + x]) {
                    if (first < 0) {
                        first = y;
                    }
                    last = y + 1;
                    break;
                }
            }
        }
        return first < 0 ? null : new int[]{first, last};
    }

    private static List<int[]> lines(boolean[] mask, int w, int h, int startX) {
        ArrayList<int[]> res = new ArrayList<>();
        int startY = -1;
        for (int y = 0; y <= h; y++) {
            boolean has = false;
            for (int x = startX; y < h && x < w && !has; x++) {
                has = mask[(y * w) + x];
            }
            if (has && startY < 0) {
                startY = y;
            }
            if (!has && startY >= 0) {
                res.add(new int[]{startY, y});
                startY = -1;
            }
        }
        return res;
    }

    private int readDistance(Panel panel, boolean[] mask, int pw, int startX, int[] ln) {
        int lh = ln[1] - ln[0];
        int rw = pw - startX;
        boolean[] crop = new boolean[rw * lh];
        for (int y = 0; y < lh; y++) {
            System.arraycopy(mask, ((ln[0] + y) * pw) + startX, crop, y * rw, rw);
        }
        ArrayList<int[]> comps = new ArrayList<>();
        for (int[] comp : components(crop, rw, lh)) {
            if (comp[4] >= 4) {
                comps.add(comp);
            }
        }
        Collections.sort(comps, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return a[0] - b[0];
            }
        });
        if (comps.isEmpty()) {
            return 0;
        }
        int[] ref = comps.get(0);
        if (comps.size() > 1 && (comps.get(1)[3] - comps.get(1)[1]) > (ref[3] - ref[1])) {
            ref = comps.get(1);
        }
        int refH = (ref[3] - ref[1]) + 1;
        int prevRight = 0;
        StringBuilder sb = new StringBuilder();
        int unitCount = 0;
        int roadStart = 0;
        for (int[] comp : comps) {
            int cw = (comp[2] - comp[0]) + 1;
            int ch = (comp[3] - comp[1]) + 1;
            if (unitCount > 0 && comp[0] - prevRight > ((double) refH) * 0.17d) {
                roadStart = comp[0] + startX;
                break;
            }
            if (ch >= ((double) refH) * 0.88d) {
                int d;
                if (unitCount > 0 || (d = digit(crop, rw, comp)) < 0) {
                    return 0;
                }
                if (d == 10) {
                    unitCount++;
                } else {
                    sb.append(d);
                }
            } else if (ch < ((double) refH) * 0.35d && cw < ((double) refH) * 0.35d) {
                if (unitCount == 0 && comp[1] - ref[1] > ((double) refH) * 0.6d && sb.length() > 0) {
                    sb.append('.');
                }
            } else {
                unitCount++;
            }
            prevRight = comp[2];
        }
        String numStr = sb.toString();
        if (!numStr.matches("\\d{1,4}(\\.\\d)?") || unitCount < 1 || unitCount > 2) {
            return 0;
        }
        if (unitCount == 1 && numStr.contains(".")) {
            return 0;
        }
        double val = Double.parseDouble(numStr);
        if (unitCount == 2) {
            val *= 1000.0d;
        }
        panel.distanceM = (int) Math.round(val);
        panel.distance = numStr + (unitCount == 2 ? "km" : "m");
        return roadStart;
    }

    private static int digit(boolean[] mask, int w, int[] comp) {
        int cw = (comp[2] - comp[0]) + 1;
        int ch = (comp[3] - comp[1]) + 1;
        float[] feat = new float[216];
        for (int y = 0; y < 18; y++) {
            for (int x = 0; x < 12; x++) {
                int hits = 0;
                for (int s = 0; s < 16; s++) {
                    int sx = comp[0] + ((int) (((x + (((s % 4) + 0.5f) / 4.0f)) * cw) / 12.0f));
                    int sy = comp[1] + ((int) (((y + (((s / 4) + 0.5f) / 4.0f)) * ch) / 18.0f));
                    if (mask[(sy * w) + sx]) {
                        hits++;
                    }
                }
                feat[(y * 12) + x] = hits / 16.0f;
            }
        }
        float ratio = ((float) cw) / ((float) ch);
        double[] scores = new double[11];
        Arrays.fill(scores, 9.0d);
        for (String tmpl : DigitShapes.DATA) {
            double diffSum = 0.0d;
            for (int i = 0; i < feat.length; i++) {
                diffSum += Math.abs(feat[i] - (Character.digit(tmpl.charAt(i + 3), 16) / 15.0f));
            }
            double score = (diffSum / feat.length) + (0.5d * Math.abs(ratio - (Integer.parseInt(tmpl.substring(1, 3)) / 100.0f)));
            int idx = tmpl.charAt(0) == 'k' ? 10 : tmpl.charAt(0) - '0';
            scores[idx] = Math.min(scores[idx], score);
        }
        int best = 0;
        for (int i = 1; i < 11; i++) {
            if (scores[i] < scores[best]) {
                best = i;
            }
        }
        double second = 9.0d;
        for (int i = 0; i < 11; i++) {
            if (i != best) {
                second = Math.min(second, scores[i]);
            }
        }
        if (scores[best] >= 0.22d || second - scores[best] <= 0.02d) {
            return -1;
        }
        return best;
    }

    // Restored 8-connected components (Flood-Fill) from Dalvik bytecode
    private static List<int[]> components(boolean[] mask, int w, int h) {
        ArrayList<int[]> list = new ArrayList<>();
        boolean[] visited = new boolean[mask.length];
        int[] stack = new int[mask.length];
        for (int i = 0; i < mask.length; i++) {
            if (!mask[i] || visited[i]) {
                continue;
            }
            int[] box = new int[]{w, h, 0, 0, 0};
            int top = 0;
            int count = 0;
            stack[top++] = i;
            visited[i] = true;
            while (top > 0) {
                int idx = stack[--top];
                int cx = idx % w;
                int cy = idx / w;
                count++;
                if (cx < box[0]) box[0] = cx;
                if (cy < box[1]) box[1] = cy;
                if (cx > box[2]) box[2] = cx;
                if (cy > box[3]) box[3] = cy;
                for (int dy = -1; dy <= 1; dy++) {
                    int ny = cy + dy;
                    if (ny < 0 || ny >= h) continue;
                    int row = ny * w;
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = cx + dx;
                        if (nx < 0 || nx >= w) continue;
                        int nIdx = row + nx;
                        if (mask[nIdx] && !visited[nIdx]) {
                            visited[nIdx] = true;
                            stack[top++] = nIdx;
                        }
                    }
                }
            }
            box[4] = count;
            list.add(box);
        }
        return list;
    }
}
