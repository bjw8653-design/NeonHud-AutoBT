package com.neonhud.navi;

public interface Pen {
    int CAMERA = 2;
    int MAIN = 0;
    int NEXT = 1;
    int PLACE = 1;
    int ROAD = 0;

    void fill(float[] pts, int color);

    void icon(int which, float x, float y, float size);

    void label(int which, float x, float y, float maxW, float maxH, int align, int color);

    void lanes(float x, float y, float w, float h);

    void line(float[] pts, float width, int color, boolean closed);

    void text(String s, float x, float y, float size, int align, int color, boolean bold);

    float textWidth(String s, float size, boolean bold);

    void vignette(float w, float h, int color, float alpha);
}
