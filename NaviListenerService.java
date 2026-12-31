package com.neonhud.navi;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

public final class NaviListenerService extends NotificationListenerService {
    static final String NAVER_MAP = "com.nhn.android.nmap";
    private static final String[] TEXT_KEYS = {
            "android.title", "android.title.big", "android.text", "android.bigText",
            "android.subText", "android.infoText", "android.summaryText", "android.shortCriticalText"
    };
    private String activeKey;
    private String lastLogged = "";

    @Override
    public void onListenerConnected() {
        NaviState.log("알림 읽기 연결됨");
        try {
            StatusBarNotification[] activeNotifications = getActiveNotifications();
            if (activeNotifications != null) {
                for (StatusBarNotification sbn : activeNotifications) {
                    onNotificationPosted(sbn);
                }
            }
        } catch (RuntimeException e) {
            NaviState.log("알림 목록 오류: " + e);
        }
    }

    @Override
    public void onListenerDisconnected() {
        NaviState.log("알림 읽기 끊김");
        NaviState.guide = null;
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && sbn.getKey().equals(this.activeKey)) {
            this.activeKey = null;
            NaviState.guide = null;
            NaviState.log("안내 알림 사라짐");
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn != null && NAVER_MAP.equals(sbn.getPackageName())) {
            try {
                read(sbn);
            } catch (RuntimeException e) {
                NaviState.log("알림 해석 오류: " + e);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void read(StatusBarNotification sbn) {
        Notification notification = sbn.getNotification();
        ArrayList<String> texts = new ArrayList<>();
        ArrayList<Bitmap> icons = new ArrayList<>();
        Bundle bundle = notification.extras;
        for (String key : TEXT_KEYS) {
            CharSequence cs = bundle.getCharSequence(key);
            if (cs != null && !texts.contains(cs.toString())) {
                texts.add(cs.toString());
            }
        }
        CharSequence[] lines = bundle.getCharSequenceArray("android.textLines");
        if (lines != null) {
            for (CharSequence cs : lines) {
                if (cs != null) {
                    texts.add(cs.toString());
                }
            }
        }
        Icon largeIcon = notification.getLargeIcon();
        if (largeIcon != null) {
            add(icons, largeIcon.loadDrawable(this));
        }

        GuideText guideText = GuideText.parse(texts);
        String method = "기본";
        if (guideText == null || icons.isEmpty()) {
            RemoteViews[] views = {notification.bigContentView, notification.contentView, notification.headsUpContentView};
            for (RemoteViews rv : views) {
                if (rv != null) {
                    ArrayList<String> viewTexts = new ArrayList<>();
                    try {
                        walk(rv.apply(this, new FrameLayout(this)), viewTexts, icons);
                        texts.addAll(viewTexts);
                        if (guideText == null) {
                            guideText = GuideText.parse(viewTexts);
                            method = "화면";
                        }
                        if (guideText != null && !icons.isEmpty()) {
                            break;
                        }
                    } catch (RuntimeException e) {
                        NaviState.log("알림 화면 펼치기 실패: " + e);
                    }
                }
            }
        }

        IconClassifier.Result bestResult = null;
        Bitmap bestBitmap = null;
        Prefs prefs = new Prefs(this);
        for (Bitmap bmp : icons) {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            IconClassifier.Result res = IconClassifier.classify(px, w, h);
            if (!res.key.isEmpty()) {
                Turn taught = prefs.taught(res.key);
                if (taught != null) {
                    res.turn = taught;
                    res.score = 2.0d;
                    bestBitmap = bmp;
                    bestResult = res;
                    break;
                }
                if (bestResult == null || (res.turn != Turn.UNKNOWN && res.score > bestResult.score)) {
                    bestBitmap = bmp;
                    bestResult = res;
                }
            }
        }

        NaviState.lastRaw = "방식=" + method + ", 진행중=" + sbn.isOngoing() + ", 항목=" + bundle.keySet()
                + "\n글자=" + texts
                + "\n아이콘 " + icons.size() + "개"
                + (bestResult == null ? "" : ", 판별=" + bestResult.turn.label + " (" + Math.round(bestResult.score * 100.0d) + ")\n아이콘값=" + bestResult.key);

        if (guideText == null) {
            if (sbn.getKey().equals(this.activeKey)) {
                this.activeKey = null;
                NaviState.guide = null;
            }
            String msg = "거리 없는 네이버 알림: " + texts;
            if (!msg.equals(this.lastLogged)) {
                this.lastLogged = msg;
                NaviState.log(msg);
            }
            return;
        }

        NaviState.Guide guide = new NaviState.Guide();
        guide.text = guideText;
        guide.icon = bestBitmap;
        guide.at = SystemClock.elapsedRealtime();
        if (guideText.turnHint != null) {
            guide.turn = guideText.turnHint;
        } else {
            guide.turn = bestResult != null ? bestResult.turn : Turn.UNKNOWN;
        }
        if (bestResult != null && bestResult.score < 2.0d) {
            prefs.addSeen(bestResult.key, bestResult.turn);
        }
        this.activeKey = sbn.getKey();
        NaviState.guide = guide;
        String summary = guideText.distance + " " + guide.turn.label;
        if (!summary.equals(this.lastLogged)) {
            this.lastLogged = summary;
            NaviState.log("안내: " + summary);
        }
    }

    private static void walk(View view, List<String> texts, List<Bitmap> icons) {
        if (view.getVisibility() == View.VISIBLE) {
            if (view instanceof TextView) {
                String t = ((TextView) view).getText().toString().trim();
                if (!t.isEmpty()) {
                    texts.add(t);
                }
            } else if (view instanceof ImageView) {
                add(icons, ((ImageView) view).getDrawable());
            } else if (view instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) view;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    walk(vg.getChildAt(i), texts, icons);
                }
            }
        }
    }

    private static void add(List<Bitmap> icons, Drawable drawable) {
        if (drawable != null) {
            Bitmap bmp = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
            int iw = Math.max(1, drawable.getIntrinsicWidth());
            int ih = Math.max(1, drawable.getIntrinsicHeight());
            float scale = 144.0f / Math.max(iw, ih);
            int dw = Math.round(iw * scale);
            int dh = Math.round(ih * scale);
            drawable.mutate().setBounds((144 - dw) / 2, (144 - dh) / 2, (144 + dw) / 2, (144 + dh) / 2);
            drawable.draw(new Canvas(bmp));
            icons.add(bmp);
        }
    }
}
