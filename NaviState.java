package com.neonhud.navi;

import android.graphics.Bitmap;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;

public final class NaviState {
    public static volatile Camera camera;
    public static volatile long demoStart;
    public static volatile Guide guide;
    public static volatile long placeAt;
    public static volatile Bitmap placeImage;
    public static volatile long speedAt;
    public static volatile int speedKmh = -1;
    public static volatile long redAt = -60000;
    public static volatile String place = "";
    public static volatile String arrived = "";
    public static volatile String arrivedInfo = "";
    public static volatile long arrivedAt = -60000;
    public static volatile String castStatus = "꺼짐";
    public static volatile String hint = "네이버지도 안내 대기 중";
    public static volatile String lastScreen = "(아직 읽은 화면 없음)";
    public static volatile String lastRaw = "(아직 받은 알림 없음)";
    private static final ArrayDeque<String> LOG = new ArrayDeque<>();

    public static final class Camera {
        public long at;
        public Bitmap label;
        public int limit;
        public long metersAt;
        public int meters = -1;
        public String kind = "";
    }

    public static final class Guide {
        public long at;
        public Bitmap icon;
        public Bitmap lanes;
        public Bitmap nextIcon;
        public Bitmap roadImage;
        public GuideText text;
        public Turn turn = Turn.UNKNOWN;
        public String nextDistance = "";
        public String laneDistance = "";
    }

    public static boolean demo() {
        return demoStart > 0;
    }

    public static int speed() {
        if (SystemClock.elapsedRealtime() - speedAt < 5000) {
            return speedKmh;
        }
        return -1;
    }

    public static void log(String str) {
        synchronized (LOG) {
            LOG.addLast(new SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(new Date()) + "  " + str);
            while (LOG.size() > 120) {
                LOG.removeFirst();
            }
        }
    }

    public static String logText() {
        StringBuilder sb = new StringBuilder();
        synchronized (LOG) {
            Iterator<String> it = LOG.iterator();
            while (it.hasNext()) {
                sb.append(it.next()).append('\n');
            }
        }
        return sb.toString();
    }
}
