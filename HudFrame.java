package com.neonhud.navi;

public final class HudFrame {
    public boolean active;
    public boolean cam;
    public int camLimit;
    public float camMeters;
    public boolean hasCamLabel;
    public boolean hasIcon;
    public boolean hasNextIcon;
    public boolean hasPlaceImage;
    public boolean hasRoadImage;
    public float laneAspect;
    public float meters;
    public boolean over;
    public boolean stale;
    public Turn turn = Turn.UNKNOWN;
    public String distance = "";
    public String road = "";
    public String remain = "";
    public String eta = "";
    public String duration = "";
    public String message = "";
    public String next = "";
    public String laneDistance = "";
    public String clock = "";
    public String camKind = "";
    public String place = "";
    public String arrived = "";
    public String arrivedInfo = "";
    public int speedKmh = -1;
    public int color = PanelReader.CYAN;
}
