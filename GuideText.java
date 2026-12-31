package com.neonhud.navi;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GuideText {
    public Turn turnHint;
    private static final Pattern DIST = Pattern.compile("^\\s*(\\d[\\d,]*(?:\\.\\d+)?)\\s*(km|m|킬로미터|미터)(?![a-zA-Z/])\\s*(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOCK = Pattern.compile("(오전|오후)\\s*\\d{1,2}:\\d{2}|\\d{1,2}:\\d{2}(\\s*[AP]M)?");
    private static final Pattern DURATION = Pattern.compile("\\d+\\s*시간(\\s*\\d+\\s*분)?|\\d+\\s*분");
    public int distanceM = -1;
    public String distance = "";
    public String road = "";
    public String remain = "";
    public String eta = "";
    public String duration = "";

    public static GuideText parse(List<String> list) {
        GuideText guideText = new GuideText();
        for (String str : list) {
            if (str != null) {
                for (String str2 : str.split("\\n")) {
                    String strTrim = str2.trim();
                    if (!strTrim.isEmpty()) {
                        if (isSummary(strTrim)) {
                            guideText.readSummary(strTrim);
                        } else {
                            Matcher matcher = DIST.matcher(strTrim);
                            if (matcher.matches()) {
                                if (guideText.distanceM < 0) {
                                    guideText.distanceM = meters(matcher.group(1), matcher.group(2));
                                    guideText.distance = matcher.group(1) + ((matcher.group(2).toLowerCase().startsWith("k") || matcher.group(2).startsWith("킬")) ? "km" : "m");
                                    String strTrim2 = matcher.group(3).replaceFirst("^(앞|후|전방)(에서)?\\s*", "").trim();
                                    if (!strTrim2.isEmpty()) {
                                        guideText.takeRoad(strTrim2);
                                    }
                                }
                            } else {
                                guideText.takeRoad(strTrim);
                            }
                        }
                    }
                }
            }
        }
        if (guideText.distanceM < 0) {
            return null;
        }
        return guideText;
    }

    private void takeRoad(String str) {
        if (!str.matches("(?i)[\\d.,]*\\s*k?m?") && !str.equals("네이버지도") && !str.equals("네이버 지도") && !str.replace(" ", "").equals("안내종료")) {
            Turn turnFromText = Turn.fromText(str);
            if (turnFromText != null && this.turnHint == null) {
                this.turnHint = turnFromText;
            }
            if (this.road.isEmpty()) {
                this.road = str;
            }
        }
    }

    private static boolean isSummary(String str) {
        return CLOCK.matcher(str).find() || str.contains("·") || str.contains("•") || DURATION.matcher(str).matches();
    }

    private void readSummary(String str) {
        Matcher matcher = CLOCK.matcher(str);
        if (this.eta.isEmpty() && matcher.find()) {
            this.eta = matcher.group();
        }
        for (String str2 : str.split("[·•|]")) {
            String strTrim = str2.trim();
            Matcher matcher2 = DIST.matcher(strTrim);
            if (this.remain.isEmpty() && matcher2.matches() && matcher2.group(3).isEmpty()) {
                this.remain = strTrim;
            }
            Matcher matcher3 = DURATION.matcher(strTrim);
            if (this.duration.isEmpty() && matcher3.find()) {
                this.duration = matcher3.group();
            }
        }
    }

    private static int meters(String str, String str2) {
        double d = Double.parseDouble(str.replace(",", ""));
        String lowerCase = str2.toLowerCase();
        if (lowerCase.startsWith("k") || lowerCase.startsWith("킬")) {
            d *= 1000.0d;
        }
        return (int) Math.round(d);
    }
}
