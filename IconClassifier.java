package com.neonhud.navi;

import java.util.EnumMap;
import java.util.Map;

public final class IconClassifier {
    private static final double MIN_MARGIN = 0.06d;
    private static final double MIN_SCORE = 0.6d;
    public static final int N = 24;
    private static final Map<Turn, boolean[][]> TEMPLATES = buildTemplates();

    public static final class Result {
        public double score;
        public Turn turn = Turn.UNKNOWN;
        public String key = "";
    }

    public static Result classify(int[] pixels, int w, int h) {
        Result result = new Result();
        boolean[] norm = normalize(foreground(pixels, w, h), w, h);
        if (norm == null) {
            return result;
        }
        result.key = key(norm);
        double best = 0.0d;
        double second = 0.0d;
        for (Map.Entry<Turn, boolean[][]> entry : TEMPLATES.entrySet()) {
            double maxSim = 0.0d;
            for (boolean[] tmpl : entry.getValue()) {
                maxSim = Math.max(maxSim, similarity(norm, tmpl));
            }
            if (maxSim > best) {
                second = best;
                best = maxSim;
                result.turn = entry.getKey();
            } else if (maxSim > second) {
                second = maxSim;
            }
        }
        result.score = best;
        if (best < MIN_SCORE || best - second < MIN_MARGIN) {
            result.turn = Turn.UNKNOWN;
        }
        return result;
    }

    private static boolean[] foreground(int[] pixels, int w, int h) {
        int transparent = 0;
        for (int c : pixels) {
            if ((c >>> 24) < 64) {
                transparent++;
            }
        }
        boolean[] fg = new boolean[pixels.length];
        if (transparent > pixels.length / 10) {
            int maxAlpha = 0;
            for (int c : pixels) {
                maxAlpha = Math.max(maxAlpha, c >>> 24);
            }
            for (int i = 0; i < pixels.length; i++) {
                fg[i] = ((double) (pixels[i] >>> 24)) > ((double) maxAlpha) * MIN_SCORE;
            }
        } else {
            int bg = pixels[w + 1];
            for (int i = 0; i < pixels.length; i++) {
                fg[i] = diff(pixels[i], bg) > 150;
            }
        }
        return fg;
    }

    private static int diff(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255))
                + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255))
                + Math.abs((a & 255) - (b & 255));
    }

    private static boolean[] normalize(boolean[] mask, int w, int h) {
        int minX = w;
        int maxX = -1;
        int minY = h;
        int maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (mask[(y * w) + x]) {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        int bw = (maxX - minX) + 1;
        int bh = (maxY - minY) + 1;
        if (bw < 4 || bh < 4) {
            return null;
        }
        double side = Math.max(bw, bh);
        double ox = minX - ((side - bw) / 2.0d);
        double oy = minY - ((side - bh) / 2.0d);
        boolean[] out = new boolean[N * N];
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int hits = 0;
                for (int s = 0; s < 9; s++) {
                    int sx = (int) Math.floor((((x + (((s % 3) + 0.5d) / 3.0d)) * side) / N) + ox);
                    int sy = (int) Math.floor((((y + (((s / 3) + 0.5d) / 3.0d)) * side) / N) + oy);
                    if (sx >= 0 && sy >= 0 && sx < w && sy < h && mask[(sy * w) + sx]) {
                        hits++;
                    }
                }
                out[(y * N) + x] = hits >= 5;
            }
        }
        return out;
    }

    private static double similarity(boolean[] a, boolean[] b) {
        return Math.min(covered(a, b), covered(b, a));
    }

    private static double covered(boolean[] a, boolean[] b) {
        int total = 0;
        double score = 0.0d;
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                if (a[(y * N) + x]) {
                    total++;
                    if (b[(y * N) + x]) {
                        score += 1.0d;
                    } else {
                        boolean near = false;
                        int[] dx = {1, -1, 0, 0};
                        int[] dy = {0, 0, 1, -1};
                        for (int k = 0; k < 4 && !near; k++) {
                            int nx = x + dx[k];
                            int ny = y + dy[k];
                            if (nx >= 0 && ny >= 0 && nx < N && ny < N && b[(ny * N) + nx]) {
                                near = true;
                            }
                        }
                        if (near) {
                            score += MIN_SCORE;
                        }
                    }
                }
            }
        }
        return total == 0 ? 0.0d : score / total;
    }

    private static String key(boolean[] bits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bits.length; i += 4) {
            int val = 0;
            for (int j = 0; j < 4; j++) {
                val = (val << 1) | (bits[i + j] ? 1 : 0);
            }
            sb.append(Integer.toHexString(val));
        }
        return sb.toString();
    }

    public static boolean[] fromKey(String hex) {
        boolean[] bits = new boolean[N * N];
        for (int i = 0; i < hex.length() && i * 4 < bits.length; i++) {
            int val = Character.digit(hex.charAt(i), 16);
            for (int j = 0; j < 4; j++) {
                bits[(i * 4) + j] = ((val >> (3 - j)) & 1) == 1;
            }
        }
        return bits;
    }

    private static Map<Turn, boolean[][]> buildTemplates() {
        EnumMap<Turn, boolean[][]> map = new EnumMap<>(Turn.class);
        both(map, Turn.LEFT, Turn.RIGHT, new double[][]{
                {72.0d, 100.0d, 72.0d, 38.0d, 66.0d, 30.0d, 30.0d, 30.0d},
                {72.0d, 100.0d, 72.0d, 30.0d, 30.0d, 30.0d},
                {65.0d, 100.0d, 65.0d, 45.0d, 60.0d, 38.0d, 30.0d, 38.0d}
        });
        both(map, Turn.SLIGHT_LEFT, Turn.SLIGHT_RIGHT, new double[][]{
                {60.0d, 100.0d, 60.0d, 60.0d, 32.0d, 32.0d},
                {60.0d, 100.0d, 60.0d, 70.0d, 40.0d, 28.0d},
                {55.0d, 100.0d, 55.0d, 50.0d, 32.0d, 27.0d}
        });
        both(map, Turn.SHARP_LEFT, Turn.SHARP_RIGHT, new double[][]{
                {65.0d, 100.0d, 65.0d, 20.0d, 30.0d, 55.0d},
                {70.0d, 100.0d, 70.0d, 15.0d, 30.0d, 60.0d}
        });
        double[][] uturnPts = {
                {75.0d, 100.0d, 75.0d, 35.0d, 68.0d, 18.0d, 52.0d, 12.0d, 37.0d, 18.0d, 30.0d, 35.0d, 30.0d, 62.0d},
                {70.0d, 100.0d, 70.0d, 15.0d, 30.0d, 15.0d, 30.0d, 62.0d}
        };
        boolean[][] uturnTmpl = new boolean[8][];
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) {
                double stroke = j == 0 ? 12.0d : 17.0d;
                uturnTmpl[(i * 4) + (j * 2)] = template(uturnPts[i], stroke, false);
                uturnTmpl[(i * 4) + (j * 2) + 1] = template(uturnPts[i], stroke, true);
            }
        }
        map.put(Turn.UTURN, uturnTmpl);
        double[] straightPts = {50.0d, 100.0d, 50.0d, 28.0d};
        map.put(Turn.STRAIGHT, new boolean[][]{
                template(straightPts, 12.0d, false),
                template(straightPts, 17.0d, false)
        });
        return map;
    }

    private static void both(Map<Turn, boolean[][]> map, Turn left, Turn right, double[][] pts) {
        boolean[][] l = new boolean[pts.length * 2][];
        boolean[][] r = new boolean[pts.length * 2][];
        for (int i = 0; i < l.length; i++) {
            double stroke = i % 2 == 0 ? 12.0d : 17.0d;
            l[i] = template(pts[i / 2], stroke, false);
            r[i] = template(pts[i / 2], stroke, true);
        }
        map.put(left, l);
        map.put(right, r);
    }

    private static boolean[] template(double[] pts, double stroke, boolean mirror) {
        boolean[] grid = new boolean[140 * 140];
        int len = pts.length;
        double ex = pts[len - 2];
        double ey = pts[len - 1];
        double dx = ex - pts[len - 4];
        double dy = ey - pts[len - 3];
        double mag = Math.hypot(dx, dy);
        double ux = dx / mag;
        double uy = dy / mag;
        for (int y = 0; y < 140; y++) {
            for (int x = 0; x < 140; x++) {
                double px = x - 20;
                double py = y - 20;
                boolean on = false;
                for (int i = 0; i + 3 < len && !on; i += 2) {
                    on = segDist(px, py, pts[i], pts[i + 1], pts[i + 2], pts[i + 3]) < stroke / 2.0d;
                }
                double proj = ((px - ex) * ux) + ((py - ey) * uy);
                if (!on && proj >= 0.0d && proj <= 26.0d) {
                    double perp = Math.abs(((px - ex) * (-uy)) + ((py - ey) * ux));
                    if (perp <= (1.0d - (proj / 26.0d)) * 21.0d) {
                        on = true;
                    }
                }
                if (py > 100.0d) {
                    on = false;
                }
                if (on) {
                    grid[(mirror ? 139 - x : x) + (y * 140)] = true;
                }
            }
        }
        return normalize(grid, 140, 140);
    }

    private static double segDist(double px, double py, double x1, double y1, double x2, double y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double t = Math.max(0.0d, Math.min(1.0d, (((px - x1) * dx) + ((py - y1) * dy)) / ((dx * dx) + (dy * dy))));
        return Math.hypot((px - x1) - (dx * t), (py - y1) - (dy * t));
    }
}
