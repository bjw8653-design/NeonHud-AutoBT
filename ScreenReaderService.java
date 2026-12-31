package com.neonhud.navi;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ScreenReaderService extends AccessibilityService {
    private static final Pattern CLOCK = Pattern.compile("(오전|오후)?\\s*\\d{1,2}:\\d{2}\\s*([AP]M)?");
    private static final Pattern DURATION = Pattern.compile("(\\d+\\s*시간\\s*)?\\d+\\s*분|\\d+\\s*시간");
    private static final Pattern REMAIN = Pattern.compile("\\d+(\\.\\d+)?\\s*km");
    public static volatile boolean running;
    private int accent;
    private long accentAt;
    private NaviState.Guide current;
    private Handler handler;
    private Bitmap laneImage;
    private long lanesAt;
    private long lastErrorLog;
    private long lastFound;
    private NaviState.Guide pending;
    private Prefs prefs;
    private HandlerThread thread;
    private int[] pixels = new int[0];
    private String laneDistance = "";
    private String lastLogged = "";
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                ScreenReaderService.this.step();
            } catch (RuntimeException e) {
                ScreenReaderService.this.error("화면 읽기 오류: " + e);
            }
            ScreenReaderService.this.handler.postDelayed(this, Build.VERSION.SDK_INT >= 31 ? 600L : 1100L);
        }
    };

    private static final class Item {
        final Rect at = new Rect();
        boolean shown;
        String text;
    }

    @Override
    protected void onServiceConnected() {
        this.prefs = new Prefs(this);
        this.thread = new HandlerThread("screen-reader");
        this.thread.start();
        this.handler = new Handler(this.thread.getLooper());
        this.handler.post(this.tick);
        running = true;
        NaviState.log("화면 읽기 연결됨");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        running = false;
        if (this.thread != null) {
            this.thread.quitSafely();
        }
        NaviState.log("화면 읽기 끊김");
        super.onDestroy();
    }

    private void step() {
        if (HudCastService.running) {
            ArrayList<Item> items = new ArrayList<>();
            if (naverVisible(items)) {
                if (Build.VERSION.SDK_INT >= 30) {
                    capture(items);
                } else {
                    NaviState.hint = "안드로이드 11 이상이 필요합니다";
                }
                return;
            }
            lost("네이버지도를 화면에 띄워 주세요", "네이버지도가 화면에 없음");
        }
    }

    private void lost(String hint, String screenLog) {
        NaviState.lastScreen = screenLog;
        if (SystemClock.elapsedRealtime() - this.lastFound >= 6000) {
            NaviState.hint = hint;
            this.pending = null;
            if (this.current != null && NaviState.guide == this.current) {
                NaviState.guide = null;
                NaviState.log("화면 안내 사라짐");
            }
            this.current = null;
        }
    }

    private boolean naverVisible(List<Item> list) {
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows == null) {
            return false;
        }
        boolean found = false;
        for (AccessibilityWindowInfo win : windows) {
            AccessibilityNodeInfo root = win.getRoot();
            if (root != null && "com.nhn.android.nmap".contentEquals(String.valueOf(root.getPackageName()))) {
                found = true;
                collect(root, list, 0);
            }
        }
        return found;
    }

    private static void collect(AccessibilityNodeInfo node, List<Item> list, int depth) {
        if (node != null && depth <= 40 && list.size() <= 200) {
            CharSequence txt = (node.getText() == null || node.getText().length() <= 0)
                    ? node.getContentDescription()
                    : node.getText();
            if (txt != null && txt.toString().trim().length() > 0 && node.isVisibleToUser()) {
                Item item = new Item();
                item.text = txt.toString().trim();
                item.shown = txt == node.getText() || (node.getText() != null && node.getText().length() > 0);
                node.getBoundsInScreen(item.at);
                list.add(item);
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                collect(node.getChild(i), list, depth + 1);
            }
        }
    }

    @SuppressLint("NewApi")
    private void capture(final List<Item> items) {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, new Executor() {
                @Override
                public void execute(Runnable r) {
                    ScreenReaderService.this.handler.post(r);
                }
            }, new AccessibilityService.TakeScreenshotCallback() {
                @Override
                public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    try {
                        ScreenReaderService.this.onShot(result, items);
                    } catch (Exception e) {
                        ScreenReaderService.this.error("화면 해석 오류: " + e);
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    if (errorCode != AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                        ScreenReaderService.this.error("화면 찍기 실패 코드 " + errorCode);
                    }
                }
            });
        } catch (RuntimeException e) {
            error("화면 찍기 불가: " + e);
        }
    }

    @SuppressLint("NewApi")
    private void onShot(AccessibilityService.ScreenshotResult result, List<Item> items) {
        HardwareBuffer hb = result.getHardwareBuffer();
        ColorSpace cs = result.getColorSpace();
        try {
            Bitmap hwBmp = Bitmap.wrapHardwareBuffer(hb, cs);
            if (hwBmp == null) {
                return;
            }
            Bitmap softBmp = hwBmp.copy(Bitmap.Config.ARGB_8888, false);
            hwBmp.recycle();
            hb.close();
            hb = null;

            float scale = Math.min(1.0f, 900.0f / Math.min(softBmp.getWidth(), softBmp.getHeight()));
            Bitmap scaled;
            if (scale < 1.0f) {
                scaled = Bitmap.createScaledBitmap(softBmp, Math.round(softBmp.getWidth() * scale), Math.round(softBmp.getHeight() * scale), true);
                softBmp.recycle();
            } else {
                scaled = softBmp;
            }
            int w = scaled.getWidth();
            int h = scaled.getHeight();
            if (this.pixels.length != w * h) {
                this.pixels = new int[w * h];
            }
            scaled.getPixels(this.pixels, 0, w, 0, 0, w, h);
            scaled.recycle();

            PanelReader.Panel panel = PanelReader.read(this.pixels, w, h);
            long now = SystemClock.elapsedRealtime();
            if (PanelReader.redAlert(this.pixels, w, h)) {
                NaviState.redAt = now;
            }
            camera(items, scale, w, h, now);
            place(items, scale, w, h, now);
            if (panel != null || !arrived(items, w, h, now)) {
                PanelReader.Lanes toll = null;
                if (panel != null) {
                    toll = PanelReader.readToll(this.pixels, w, h);
                    if (toll == null) {
                        toll = PanelReader.readLanes(this.pixels, w, h);
                    }
                    int roadColor = PanelReader.roadColor(this.pixels, w, h, panel, toll);
                    if (roadColor != 0) {
                        this.accent = roadColor;
                        this.accentAt = now;
                    } else if (now - this.accentAt > 1500) {
                        this.accent = 0;
                    }
                }
                if (toll != null) {
                    this.laneImage = Bitmap.createBitmap(toll.pixels, toll.width, toll.height, Bitmap.Config.ARGB_8888);
                    this.laneDistance = toll.distance;
                    this.lanesAt = now;
                } else if (now - this.lanesAt > 2000) {
                    this.laneImage = null;
                    this.laneDistance = "";
                }
                understand(panel, items, scale, w, h);
            }
        } finally {
            if (hb != null) {
                hb.close();
            }
        }
    }

    private void camera(List<Item> list, float scale, int w, int h, long now) {
        PanelReader.Camera cam = PanelReader.readCamera(this.pixels, w, h);
        NaviState.Camera prev = NaviState.camera;
        NaviState.Camera activePrev = (prev == null || now - prev.at <= 2500) ? prev : null;
        if (cam != null) {
            NaviState.Camera nc = new NaviState.Camera();
            nc.at = now;
            nc.limit = cam.limit;
            nc.meters = cam.distanceM;
            nc.metersAt = now;
            for (Item item : inside(list, cam.label, scale)) {
                if (item.shown && nc.kind.isEmpty() && item.text.matches(".*[가-힣].*")) {
                    nc.kind = item.text;
                }
            }
            if (nc.limit == 0) {
                for (Item item : inside(list, cam.sign, scale)) {
                    if (item.text.matches("[2-9]0|1[0-2]0")) {
                        nc.limit = Integer.parseInt(item.text);
                    }
                }
            }
            if (nc.meters < 0) {
                GuideText gt = panelText(list, cam.dist, scale);
                if (gt != null) {
                    nc.meters = gt.distanceM;
                }
            }
            if (nc.kind.isEmpty()) {
                nc.label = darkImage(cam.label, w);
            }
            if (activePrev != null) {
                if (nc.limit == 0) {
                    nc.limit = activePrev.limit;
                }
                if (nc.meters < 0) {
                    nc.meters = activePrev.meters;
                    nc.metersAt = activePrev.metersAt;
                }
            } else {
                NaviState.log("단속 카메라: " + nc.kind + " " + nc.limit + " / " + nc.meters + "m");
            }
            NaviState.camera = nc;
        }
    }

    private static List<Item> inside(List<Item> list, int[] box, float scale) {
        ArrayList<Item> res = new ArrayList<>();
        for (Item item : list) {
            float cx = item.at.exactCenterX() * scale;
            float cy = item.at.exactCenterY() * scale;
            if (cx > box[0] && cx < box[2] && cy > box[1] && cy < box[3]) {
                res.add(item);
            }
        }
        return res;
    }

    private static boolean isName(String str) {
        return str.length() >= 2
                && str.matches("(?s).*[가-힣].*")
                && !CLOCK.matcher(str).find()
                && !DURATION.matcher(str).matches()
                && !str.replace(" ", "").matches("안내종료|다시안내|전체경로|남은시간|도착시간|도착|km|m");
    }

    private void place(List<Item> list, float scale, int w, int h, long now) {
        boolean landscape = w > h;
        Item best = null;
        for (Item item : list) {
            float cx = item.at.exactCenterX() * scale;
            float cy = item.at.exactCenterY() * scale;
            if (item.shown && isName(item.text)
                    && cy >= (landscape ? 0.88f : 0.9f) * h
                    && (!landscape || cx >= w * 0.45f)) {
                if (best == null || item.at.width() > best.at.width()) {
                    best = item;
                }
            }
        }
        if (best != null) {
            NaviState.place = best.text.replace('\n', ' ');
            NaviState.placeImage = null;
            NaviState.placeAt = now;
        } else {
            int[] pb = PanelReader.placeBox(this.pixels, w, h);
            if (pb != null) {
                NaviState.place = "";
                NaviState.placeImage = whiteImage(pb, w);
                NaviState.placeAt = now;
            }
        }
    }

    private boolean arrived(List<Item> list, int w, int h, long now) {
        Item retryBtn = null;
        Item destItem = null;
        for (Item item : list) {
            if (item.text.replace(" ", "").equals("다시안내")) {
                retryBtn = item;
            }
        }
        if (retryBtn == null && !PanelReader.endButton(this.pixels, w, h)) {
            return false;
        }
        String info = "";
        if (retryBtn != null) {
            StringBuilder sb = new StringBuilder();
            for (Item item : list) {
                int cx = item.at.centerX();
                if (item.at.centerY() < retryBtn.at.top && cx >= retryBtn.at.left && cx <= retryBtn.at.right) {
                    sb.append(item.text).append(' ');
                    if (item.shown && isName(item.text) && (destItem == null || item.at.top < destItem.at.top)) {
                        destItem = item;
                    }
                }
            }
            Matcher m1 = REMAIN.matcher(sb);
            Matcher m2 = DURATION.matcher(sb);
            if (m1.find()) {
                info = m1.group();
            }
            if (m2.find()) {
                info = info + (info.isEmpty() ? "" : " · ") + m2.group();
            }
        }
        if (now - NaviState.arrivedAt > 4000) {
            NaviState.log("도착 화면: " + (destItem == null ? "이름 못 읽음" : destItem.text));
        }
        NaviState.arrived = destItem == null ? "목적지에 도착했습니다" : destItem.text.replace('\n', ' ');
        NaviState.arrivedInfo = info;
        NaviState.arrivedAt = now;
        NaviState.guide = null;
        this.pending = null;
        this.current = null;
        return true;
    }

    private void understand(PanelReader.Panel panel, List<Item> list, float scale, int w, int h) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size() && i < 60; i++) {
            sb.append(list.get(i).text.replace('\n', ' ')).append(" | ");
        }
        String summary = "화면 " + w + "x" + h + ", 안내판="
                + (panel == null ? "못 찾음" : panel.distance + " " + panel.turn.turn.label + " (" + Math.round(panel.turn.score * 100.0d) + ")\n아이콘값=" + panel.turn.key)
                + ((panel == null || panel.next == null) ? "" : "\n다음=" + panel.next.distance + " " + panel.next.turn.turn.label + ", 아이콘값=" + panel.next.turn.key)
                + "\n차선=" + (this.laneImage == null ? "없음" : this.laneImage.getWidth() + "x" + this.laneImage.getHeight() + " " + this.laneDistance)
                + "\n유도선 색=" + Integer.toHexString(this.accent)
                + ", 카메라=" + (NaviState.camera == null ? "없음" : NaviState.camera.kind + " " + NaviState.camera.limit + " " + NaviState.camera.meters + "m")
                + ", 장소=" + NaviState.place
                + "\n화면 글자=" + sb;
        NaviState.lastScreen = summary;
        if (panel == null) {
            lost("안내 화면을 찾는 중", summary);
            return;
        }
        GuideText gt = panelText(list, panel.box, scale);
        if (gt != null && panel.distanceM >= 0) {
            if (Math.abs(gt.distanceM - panel.distanceM) > Math.max(50, panel.distanceM / 10)) {
                gt = null;
            } else {
                gt.distanceM = panel.distanceM;
                gt.distance = panel.distance;
            }
        }
        boolean fromText = gt != null;
        if (gt == null) {
            if (panel.distanceM >= 0) {
                gt = new GuideText();
                gt.distanceM = panel.distanceM;
                gt.distance = panel.distance;
            } else {
                lost("안내 화면을 찾는 중", summary);
                return;
            }
        }
        bottomText(gt, list, h / scale);
        NaviState.Guide guide = new NaviState.Guide();
        guide.text = gt;
        guide.at = SystemClock.elapsedRealtime();
        guide.icon = iconImage(panel, w, this.accent);
        guide.lanes = this.laneImage;
        guide.laneDistance = this.laneDistance;
        if (panel.next != null) {
            guide.nextDistance = panel.next.distance;
            guide.nextIcon = iconImage(panel.next, w, 0);
        }
        if (gt.road.isEmpty() && panel.road != null) {
            guide.roadImage = whiteImage(panel.road, w);
        }
        Turn taught = panel.turn.key.isEmpty() ? null : this.prefs.taught(panel.turn.key);
        guide.turn = taught != null ? taught : panel.turn.turn;
        this.lastFound = guide.at;
        if (this.current != null && !follows(this.current, guide)) {
            boolean confirmed = this.pending != null && follows(this.pending, guide);
            this.pending = guide;
            if (!confirmed) {
                return;
            }
        }
        this.pending = null;
        this.current = guide;
        NaviState.guide = guide;
        if (taught == null && !panel.turn.key.isEmpty()) {
            this.prefs.addSeen(panel.turn.key, panel.turn.turn);
        }
        String logMsg = guide.turn.label + (fromText ? " (글자)" : " (그림)");
        if (!logMsg.equals(this.lastLogged)) {
            this.lastLogged = logMsg;
            NaviState.log("화면 안내: " + gt.distance + " " + logMsg);
        }
    }

    private static boolean follows(NaviState.Guide prev, NaviState.Guide next) {
        return prev.turn == next.turn
                && next.text.distanceM <= prev.text.distanceM + 30
                && next.text.distanceM >= prev.text.distanceM - Math.max(150, prev.text.distanceM / 10);
    }

    private static GuideText panelText(List<Item> list, int[] box, float scale) {
        List<Item> insideList = inside(list, box, scale);
        Collections.sort(insideList, new Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return a.at.top != b.at.top ? a.at.top - b.at.top : a.at.left - b.at.left;
            }
        });
        ArrayList<String> texts = new ArrayList<>();
        for (Item item : insideList) {
            String raw = item.text;
            String combined = raw;
            if (raw.matches("[\\d.,]+")) {
                for (Item other : insideList) {
                    if (other.text.matches("k?m")) {
                        combined = raw + other.text;
                        break;
                    }
                }
            }
            texts.add(combined);
        }
        return GuideText.parse(texts);
    }

    private static void bottomText(GuideText gt, List<Item> list, float rawHeight) {
        StringBuilder sb = new StringBuilder();
        for (Item item : list) {
            if (item.at.top > 0.8f * rawHeight) {
                sb.append(item.text).append(' ');
            }
        }
        Matcher mClock = CLOCK.matcher(sb);
        if (mClock.find()) {
            gt.eta = mClock.group().trim();
        }
        Matcher mDur = DURATION.matcher(sb);
        if (mDur.find()) {
            gt.duration = mDur.group();
        }
        Matcher mRem = REMAIN.matcher(sb);
        if (mRem.find()) {
            gt.remain = mRem.group().replace(" ", "");
        }
    }

    private Bitmap iconImage(PanelReader.Panel panel, int w, int accent) {
        return Bitmap.createBitmap(
                PanelReader.hudIcon(this.pixels, w, panel, accent),
                panel.icon[2] - panel.icon[0],
                panel.icon[3] - panel.icon[1],
                Bitmap.Config.ARGB_8888
        );
    }

    private Bitmap whiteImage(int[] box, int w) {
        int x0 = Math.max(0, box[0]);
        int y0 = Math.max(0, box[1]);
        int cw = Math.min(w, box[2]) - x0;
        int ch = Math.min(this.pixels.length / w, box[3]) - y0;
        if (cw <= 0 || ch <= 0) {
            return null;
        }
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                out[(y * cw) + x] = (((int) (255.0f * PanelReader.white(this.pixels[(((y + y0) * w) + x) + x0]))) << 24) | 16777215;
            }
        }
        return Bitmap.createBitmap(out, cw, ch, Bitmap.Config.ARGB_8888);
    }

    private Bitmap darkImage(int[] box, int w) {
        int pad = (box[3] - box[1]) / 6;
        int x0 = box[0] + pad;
        int y0 = box[1] + pad;
        int cw = (box[2] - box[0]) - (pad * 2);
        int ch = (box[3] - box[1]) - (pad * 2);
        if (cw <= 0 || ch <= 0) {
            return null;
        }
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                out[(y * cw) + x] = (Math.max(0, Math.min(255, (150 - ((this.pixels[(((y + y0) * w) + x) + x0] >> 8) & 255)) * 3)) << 24) | 16777215;
            }
        }
        return Bitmap.createBitmap(out, cw, ch, Bitmap.Config.ARGB_8888);
    }

    private void error(String msg) {
        long now = SystemClock.elapsedRealtime();
        if (now - this.lastErrorLog > 10000) {
            this.lastErrorLog = now;
            NaviState.log(msg);
        }
    }
}
