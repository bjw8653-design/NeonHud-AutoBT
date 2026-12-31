package com.neonhud.navi;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Prefs {
    private final SharedPreferences p;
    public static final String[] COLOR_NAMES = {"시안", "초록", "주황", "흰색"};
    public static final int[] COLORS = {PanelReader.CYAN, -13238406, -25298, -1};
    public static final int[] FPS = {10, 15, 20};

    private static final String KEY_BT_AUTO = "bt_auto_enabled";
    private static final String KEY_BT_TARGETS = "bt_target_addresses";
    private static final String KEY_BT_NAME_PREFIX = "bt_target_name_";
    private static final String KEY_BT_LAST_EVENT = "bt_last_event";

    public Prefs(Context context) {
        this.p = context.getSharedPreferences("hud", 0);
    }

    public int colorIndex() {
        return this.p.getInt("color", 0);
    }

    public int color() {
        return COLORS[colorIndex()];
    }

    public void setColorIndex(int i) {
        this.p.edit().putInt("color", i).apply();
    }

    public int fpsIndex() {
        return this.p.getInt("fps", 0);
    }

    public int fps() {
        return FPS[fpsIndex()];
    }

    public void setFpsIndex(int i) {
        this.p.edit().putInt("fps", i).apply();
    }

    public boolean btAutoEnabled() {
        return this.p.getBoolean(KEY_BT_AUTO, false);
    }

    public void setBtAutoEnabled(boolean enabled) {
        this.p.edit().putBoolean(KEY_BT_AUTO, enabled).apply();
    }

    public Set<String> btTargetAddresses() {
        Set<String> saved = this.p.getStringSet(KEY_BT_TARGETS, Collections.<String>emptySet());
        return saved == null ? new HashSet<String>() : new HashSet<String>(saved);
    }

    public String btTargetName(String address) {
        return this.p.getString(KEY_BT_NAME_PREFIX + address, address);
    }

    public void setBtTargets(Map<String, String> addressToName) {
        SharedPreferences.Editor editor = this.p.edit();
        for (String key : this.p.getAll().keySet()) {
            if (key.startsWith(KEY_BT_NAME_PREFIX)) {
                editor.remove(key);
            }
        }
        Set<String> addresses = new HashSet<>(addressToName.keySet());
        editor.putStringSet(KEY_BT_TARGETS, addresses);
        for (Map.Entry<String, String> entry : addressToName.entrySet()) {
            editor.putString(KEY_BT_NAME_PREFIX + entry.getKey(), entry.getValue());
        }
        editor.apply();
    }

    public String btTargetSummary() {
        Set<String> addresses = btTargetAddresses();
        if (addresses.isEmpty()) {
            return "미선택 (아래 버튼으로 차량/HUD 선택)";
        }
        List<String> names = new ArrayList<>();
        for (String addr : addresses) {
            names.add(btTargetName(addr));
        }
        Collections.sort(names);
        if (names.size() == 1) {
            return names.get(0);
        }
        return names.get(0) + " 외 " + (names.size() - 1) + "개";
    }

    public String lastBtEvent() {
        return this.p.getString(KEY_BT_LAST_EVENT, "대기 중 (블루투스 이벤트 없음)");
    }

    public void setLastBtEvent(String event) {
        this.p.edit().putString(KEY_BT_LAST_EVENT, event).apply();
    }

    public Turn taught(String str) {
        for (Map.Entry<String, ?> entry : this.p.getAll().entrySet()) {
            if (entry.getKey().startsWith("icon_") && same(entry.getKey().substring(5), str)) {
                return Turn.valueOf((String) entry.getValue());
            }
        }
        return null;
    }

    private static boolean same(String str, String str2) {
        if (str.length() != str2.length()) {
            return false;
        }
        int bitCount = 0;
        for (int i = 0; i < str.length(); i++) {
            bitCount += Integer.bitCount(Character.digit(str.charAt(i), 16) ^ Character.digit(str2.charAt(i), 16));
        }
        return bitCount <= 30;
    }

    public void teach(String str, Turn turn) {
        if (turn != null) {
            this.p.edit().putString("icon_" + str, turn.name()).apply();
        } else {
            this.p.edit().remove("icon_" + str).apply();
        }
    }

    public List<String[]> seen() {
        ArrayList<String[]> arrayList = new ArrayList<>();
        for (String str : this.p.getString("seen", "").split("\n")) {
            if (str.contains(",")) {
                arrayList.add(str.split(","));
            }
        }
        return arrayList;
    }

    public void addSeen(String str, Turn turn) {
        List<String[]> listSeen = seen();
        Iterator<String[]> it = listSeen.iterator();
        while (it.hasNext()) {
            if (same(it.next()[0], str)) {
                return;
            }
        }
        StringBuilder sb = new StringBuilder(str + "," + turn.name());
        for (int i = 0; i < listSeen.size() && i < 39; i++) {
            sb.append('\n').append(listSeen.get(i)[0]).append(',').append(listSeen.get(i)[1]);
        }
        this.p.edit().putString("seen", sb.toString()).apply();
    }
}
