package com.neonhud.navi;

public enum Turn {
    STRAIGHT("직진", 0),
    LEFT("좌회전", -90),
    RIGHT("우회전", 90),
    SLIGHT_LEFT("왼쪽 방향", -42),
    SLIGHT_RIGHT("오른쪽 방향", 42),
    SHARP_LEFT("급좌회전", -135),
    SHARP_RIGHT("급우회전", 135),
    UTURN("유턴", -180),
    ARRIVE("도착", 0),
    UNKNOWN("모름(원본 아이콘)", 0);

    public final int angle;
    public final String label;

    Turn(String label, int angle) {
        this.label = label;
        this.angle = angle;
    }

    public static Turn fromText(String str) {
        if (str == null) {
            return null;
        }
        String s = str.replace(" ", "");
        if (s.contains("유턴") || s.contains("U턴")) {
            return UTURN;
        }
        if (s.contains("급좌회전")) {
            return SHARP_LEFT;
        }
        if (s.contains("급우회전")) {
            return SHARP_RIGHT;
        }
        if (s.contains("좌회전")) {
            return LEFT;
        }
        if (s.contains("우회전")) {
            return RIGHT;
        }
        if (s.contains("왼쪽")) {
            return SLIGHT_LEFT;
        }
        if (s.contains("오른쪽")) {
            return SLIGHT_RIGHT;
        }
        if (s.contains("목적지") || s.contains("도착지")) {
            return ARRIVE;
        }
        if (s.contains("직진")) {
            return STRAIGHT;
        }
        return null;
    }
}
