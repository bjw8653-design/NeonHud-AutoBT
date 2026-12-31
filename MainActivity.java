package com.neonhud.navi;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int REQ_LOCATION = 1;
    private static final int REQ_BT_PICK = 2;
    private static final int REQ_BT_TOGGLE = 3;

    private TextView access;
    private Button accessBtn;
    private TextView btPermText;
    private TextView btStatusText;
    private TextView btEventText;
    private Button btAutoBtn;
    private TextView cast;
    private Button castBtn;
    private Button colorBtn;
    private Button demoBtn;
    private float dp;
    private Button fpsBtn;
    private TextView guide;
    private Prefs prefs;
    private LinearLayout root;
    private TextView screen;
    private Button screenBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            MainActivity.this.refresh();
            MainActivity.this.handler.postDelayed(this, 500L);
        }
    };

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        this.dp = getResources().getDisplayMetrics().density;
        this.prefs = new Prefs(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean landscape = getResources().getConfiguration().orientation == 2;
        LinearLayout container = new LinearLayout(this);
        container.setBackgroundColor(-16052460);
        container.setFitsSystemWindows(true);
        LinearLayout col1 = column(container);
        LinearLayout col2 = landscape ? column(container) : col1;
        setContentView(container);

        this.root = col1;
        text("네온 HUD 내비", 24, -1, 0);
        this.root.addView(
                new HudView(this),
                new LinearLayout.LayoutParams(-1, ((getResources().getDisplayMetrics().widthPixels / (landscape ? 2 : 1)) - (px(18) * 2)) / 2)
        );
        text("HUD에 보이는 화면 미리보기", 13, -7363659, 4);
        if (landscape) {
            castButtons();
        }

        this.root = col2;
        head("1. 네이버지도 안내 읽기");
        this.screen = text("", 15, -1, 2);
        this.screenBtn = button("화면 읽기 허용하기", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.toast("‘설치된 앱’에서 ‘네온 HUD 내비’를 켜 주세요.");
                MainActivity.this.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        this.access = text("", 15, -1, 10);
        this.accessBtn = button("알림 접근 허용하기", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            }
        });
        this.guide = text("", 15, -4601900, 4);

        // Battery Saver & Bluetooth Auto Accessibility ON/OFF card
        buildBtAutoCard();

        head("2. KIVIC HUD 연결");
        text("폰의 모바일 핫스팟을 켜고, 키빅 앱에서 ‘화면미러링모드’를 고르세요. 화면 녹화를 허용할지 묻는 창이 뜨면 ‘취소’를 누르세요. 화면은 이 앱이 대신 보냅니다.", 14, -4601900, 2);
        button("키빅 앱 열기", launch("com.kivic.hudcontrol", "키빅 HUD 앱이 설치되어 있지 않습니다."));
        if (!landscape) {
            castButtons();
        }

        head("설정");
        this.colorBtn = button("", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.prefs.setColorIndex((MainActivity.this.prefs.colorIndex() + 1) % Prefs.COLORS.length);
                MainActivity.this.refresh();
            }
        });
        this.fpsBtn = button("", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.prefs.setFpsIndex((MainActivity.this.prefs.fpsIndex() + 1) % Prefs.FPS.length);
                if (HudCastService.running) {
                    MainActivity.this.toast("전송을 껐다 켜면 적용됩니다.");
                }
                MainActivity.this.refresh();
            }
        });
        button("회전 아이콘 확인·수정", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.icons();
            }
        });
        button("폰 전체화면으로 보기", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.startActivity(new Intent(MainActivity.this, HudActivity.class));
            }
        });
        button("진단 내용 공유", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.share();
            }
        });
        text("진단 내용에는 네이버지도 화면의 글자(장소, 도로명)와 폰의 네트워크 주소가 들어 있습니다.", 13, -7363659, 4);
    }

    private void buildBtAutoCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(14), px(14), px(14), px(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF171D35);
        bg.setCornerRadius(px(12));
        bg.setStroke(px(1), 0xFF3A446E);
        card.setBackground(bg);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = px(16);
        cardLp.bottomMargin = px(4);
        this.root.addView(card, cardLp);

        TextView title = new TextView(this);
        title.setText("[배터리 절전 & 블루투스 접근성 자동 ON/OFF]");
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFFC5B4FF);
        card.addView(title);

        this.btPermText = cardLine(card, 8);
        this.btStatusText = cardLine(card, 4);
        this.btEventText = cardLine(card, 4);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(-1, -2);
        r1Lp.topMargin = px(12);
        card.addView(row1, r1Lp);

        rowButton(row1, "차량 BT 선택", 0, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MainActivity.this.openBluetoothPicker();
            }
        });
        this.btAutoBtn = rowButton(row1, "자동 ON/OFF", px(6), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MainActivity.this.toggleBtAuto();
            }
        });
        rowButton(row1, "ADB 명령 복사", px(6), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MainActivity.this.copyAdbCommand();
            }
        });

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(-1, -2);
        r2Lp.topMargin = px(8);
        card.addView(row2, r2Lp);

        rowButton(row2, "접근성 즉시 켜기", 0, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MainActivity.this.manualAccessibility(true);
            }
        });
        rowButton(row2, "접근성 즉시 끄기", px(8), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MainActivity.this.manualAccessibility(false);
            }
        });
    }

    private TextView cardLine(LinearLayout parent, int topDp) {
        TextView tv = new TextView(this);
        tv.setTextSize(13.5f);
        tv.setTextColor(0xFFE2E6F3);
        tv.setLineSpacing(0.0f, 1.15f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(topDp);
        parent.addView(tv, lp);
        return tv;
    }

    private Button rowButton(LinearLayout row, String label, int leftMarginPx, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13.0f);
        b.setTextColor(-1);
        b.setPadding(px(6), px(6), px(6), px(6));
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF283358);
        bg.setCornerRadius(px(8));
        b.setBackground(bg);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(44), 1.0f);
        lp.leftMargin = leftMarginPx;
        row.addView(b, lp);
        return b;
    }

    private boolean hasBluetoothConnectPermission() {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
    }

    private void openBluetoothPicker() {
        if (!hasBluetoothConnectPermission()) {
            requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, REQ_BT_PICK);
            return;
        }
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            toast("이 기기에서 블루투스를 사용할 수 없습니다.");
            return;
        }
        Set<BluetoothDevice> bonded;
        try {
            bonded = adapter.getBondedDevices();
        } catch (SecurityException e) {
            toast("블루투스 기기 목록 접근 권한이 필요합니다.");
            return;
        }
        if (bonded == null || bonded.isEmpty()) {
            toast("페어링된 블루투스 기기가 없습니다. 먼저 차량/HUD를 페어링하세요.");
            return;
        }
        final List<BluetoothDevice> devices = new ArrayList<>(bonded);
        Collections.sort(devices, new Comparator<BluetoothDevice>() {
            @Override
            public int compare(BluetoothDevice a, BluetoothDevice b) {
                return safeBtName(a).compareToIgnoreCase(safeBtName(b));
            }
        });
        Set<String> selected = this.prefs.btTargetAddresses();
        final String[] labels = new String[devices.size()];
        final boolean[] checked = new boolean[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            BluetoothDevice d = devices.get(i);
            String name = safeBtName(d);
            String addr = d.getAddress();
            labels[i] = name + "\n(" + addr + ")";
            checked[i] = selected.contains(addr);
        }
        new AlertDialog.Builder(this)
                .setTitle("차량 또는 HUD 블루투스 선택 (복수 선택 가능)")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("저장", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Map<String, String> picked = new HashMap<>();
                        for (int i = 0; i < devices.size(); i++) {
                            if (checked[i]) {
                                BluetoothDevice d = devices.get(i);
                                picked.put(d.getAddress(), safeBtName(d));
                            }
                        }
                        MainActivity.this.prefs.setBtTargets(picked);
                        MainActivity.this.toast(picked.isEmpty() ? "선택이 해제되었습니다." : "대상 저장됨: " + MainActivity.this.prefs.btTargetSummary());
                        MainActivity.this.refresh();
                    }
                })
                .setNeutralButton("전체 해제", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        MainActivity.this.prefs.setBtTargets(new HashMap<String, String>());
                        MainActivity.this.toast("선택된 블루투스 기기를 모두 해제했습니다.");
                        MainActivity.this.refresh();
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private String safeBtName(BluetoothDevice d) {
        try {
            String name = d.getName();
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
        } catch (SecurityException ignored) {
        }
        return d.getAddress();
    }

    private void toggleBtAuto() {
        boolean next = !this.prefs.btAutoEnabled();
        if (next && !hasBluetoothConnectPermission()) {
            requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, REQ_BT_TOGGLE);
            return;
        }
        this.prefs.setBtAutoEnabled(next);
        if (next) {
            if (!AccessibilityAutoHelper.hasWriteSecureSettings(this)) {
                toast("자동 ON/OFF를 켰습니다. 동작하려면 ‘ADB 명령 복사’로 권한을 부여하세요.");
            } else if (this.prefs.btTargetAddresses().isEmpty()) {
                toast("자동 ON/OFF를 켰습니다. ‘차량 BT 선택’에서 대상 기기를 선택하세요.");
            } else {
                toast("블루투스 접근성 자동 ON/OFF가 켜졌습니다.");
            }
        } else {
            toast("블루투스 접근성 자동 ON/OFF가 꺼졌습니다.");
        }
        refresh();
    }

    private void copyAdbCommand() {
        String cmd = AccessibilityAutoHelper.adbGrantCommand(this);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("ADB Command", cmd));
        }
        toast("ADB 명령어가 클립보드에 복사되었습니다.");
        new AlertDialog.Builder(this)
                .setTitle("ADB 권한 부여 방법")
                .setMessage("아래 명령어가 클립보드에 복사되었습니다.\n\n[PC ADB]\n" + cmd
                        + "\n\n[Shizuku / 무선 ADB 셸]\npm grant " + getPackageName() + " " + AccessibilityAutoHelper.PERM_WRITE_SECURE_SETTINGS)
                .setPositiveButton("확인", null)
                .show();
    }

    private void manualAccessibility(boolean enable) {
        if (!AccessibilityAutoHelper.hasWriteSecureSettings(this)) {
            toast("자동 제어 권한(WRITE_SECURE_SETTINGS)이 없습니다. 먼저 ‘ADB 명령 복사’로 권한을 부여하세요.");
            return;
        }
        boolean ok = AccessibilityAutoHelper.setAccessibilityEnabled(this, enable);
        if (ok) {
            toast(enable ? "접근성 서비스를 켰습니다." : "접근성 서비스를 껐습니다.");
        } else {
            toast("접근성 제어에 실패했습니다. 권한 상태를 확인하세요.");
        }
        refresh();
    }

    private void castButtons() {
        head(getResources().getConfiguration().orientation == 2 ? "HUD로 보내기" : "3. HUD로 보내기");
        this.cast = text("", 15, -1, 2);
        this.castBtn = button("", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                MainActivity.this.toggleCast();
            }
        });
        this.demoBtn = button("", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                NaviState.demoStart = NaviState.demo() ? 0L : SystemClock.elapsedRealtime();
                MainActivity.this.refresh();
            }
        });
        button("네이버지도 열기", launch("com.nhn.android.nmap", "네이버지도가 설치되어 있지 않습니다."));
    }

    @Override
    protected void onResume() {
        super.onResume();
        this.handler.post(this.tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        this.handler.removeCallbacks(this.tick);
    }

    private boolean hasAccess() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName() + "/");
    }

    private boolean hasScreen() {
        return AccessibilityAutoHelper.isAccessibilityEnabled(this);
    }

    private void refresh() {
        boolean hasScreen = hasScreen();
        this.screen.setText(hasScreen
                ? "✓ 화면 읽기 허용됨. 네이버지도를 화면에 띄워 두세요."
                : "안드로이드 12 이하는 알림에 경로가 없어 네이버지도 화면의 안내판을 읽어야 합니다. 전송 중이고 네이버지도가 떠 있을 때만 읽으며, 화면은 저장하지 않습니다.");
        this.screenBtn.setVisibility(hasScreen ? View.GONE : View.VISIBLE);

        boolean hasAccess = hasAccess();
        this.access.setText(hasAccess
                ? "✓ 알림 접근 허용됨"
                : "안드로이드 16처럼 알림에 경로가 나오는 폰은 알림 접근도 허용하세요. 다른 앱의 알림은 읽지 않습니다.");
        this.accessBtn.setVisibility(hasAccess ? View.GONE : View.VISIBLE);

        NaviState.Guide g = NaviState.guide;
        String guideStr;
        if (!hasAccess && !hasScreen) {
            guideStr = "";
        } else if (g == null) {
            guideStr = "네이버지도에서 길안내를 시작하면 여기에 표시됩니다.";
        } else {
            guideStr = g.text.distance + " · " + g.turn.label
                    + (g.text.road.isEmpty() ? "" : " · " + g.text.road)
                    + "\n" + ((SystemClock.elapsedRealtime() - g.at) / 1000) + "초 전에 갱신";
        }
        this.guide.setText(guideStr);

        // Update BT Auto Accessibility card
        boolean hasSecure = AccessibilityAutoHelper.hasWriteSecureSettings(this);
        this.btPermText.setText("• 자동 제어 권한(WRITE_SECURE_SETTINGS): " + (hasSecure ? "★ 허용됨" : "미허용 (ADB 명령 필요)"));
        this.btPermText.setTextColor(hasSecure ? 0xFF42F5B3 : 0xFFFFB84D);

        boolean btAuto = this.prefs.btAutoEnabled();
        this.btStatusText.setText("• BT 자동 ON/OFF: " + (btAuto ? "켜짐" : "꺼짐") + " | 대상: " + this.prefs.btTargetSummary());
        this.btEventText.setText("• 최근 BT 이벤트: " + this.prefs.lastBtEvent());
        if (this.btAutoBtn != null) {
            this.btAutoBtn.setText(btAuto ? "자동 ON 중" : "자동 ON/OFF");
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(btAuto ? 0xFF1F6F78 : 0xFF283358);
            bg.setCornerRadius(px(8));
            this.btAutoBtn.setBackground(bg);
        }

        this.cast.setText(NaviState.castStatus);
        this.castBtn.setText(HudCastService.running ? "전송 끄기" : "HUD로 전송 시작");
        this.demoBtn.setText(NaviState.demo() ? "데모 끄기" : "데모 주행 켜기");
        this.colorBtn.setText("색상: " + Prefs.COLOR_NAMES[this.prefs.colorIndex()]);
        this.fpsBtn.setText("초당 화면 수: " + this.prefs.fps() + "장");
    }

    private void toggleCast() {
        if (!HudCastService.running) {
            if (checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"}, REQ_LOCATION);
                return;
            }
            startCast();
            return;
        }
        stopService(new Intent(this, HudCastService.class));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_LOCATION) {
            if (grantResults.length > 0) {
                startCast();
            }
        } else if (requestCode == REQ_BT_PICK) {
            if (hasBluetoothConnectPermission()) {
                openBluetoothPicker();
            } else {
                toast("근처 기기(블루투스) 권한을 허용해야 차량 BT를 선택할 수 있습니다.");
            }
        } else if (requestCode == REQ_BT_TOGGLE) {
            if (hasBluetoothConnectPermission()) {
                toggleBtAuto();
            } else {
                toast("근처 기기(블루투스) 권한이 필요합니다.");
            }
        }
    }

    private void startCast() {
        startForegroundService(new Intent(this, HudCastService.class));
    }

    private View.OnClickListener launch(final String pkg, final String missingMsg) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent i = MainActivity.this.getPackageManager().getLaunchIntentForPackage(pkg);
                if (i == null) {
                    MainActivity.this.toast(missingMsg);
                } else {
                    MainActivity.this.startActivity(i);
                }
            }
        };
    }

    private void icons() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(px(16), px(8), px(16), px(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        for (final String[] entry : this.prefs.seen()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            ImageView iv = new ImageView(this);
            BitmapDrawable bd = new BitmapDrawable(getResources(), thumb(entry[0]));
            bd.setFilterBitmap(false);
            iv.setImageDrawable(bd);
            row.addView(iv, new LinearLayout.LayoutParams(px(48), px(48)));
            final Button btn = new Button(this);
            Turn taught = this.prefs.taught(entry[0]);
            btn.setText(taught != null ? taught.label + " (직접 지정)" : Turn.valueOf(entry[1]).label);
            btn.setAllCaps(false);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    MainActivity.this.choose(entry[0], btn);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1.0f);
            lp.leftMargin = px(12);
            row.addView(btn, lp);
            list.addView(row);
        }
        if (list.getChildCount() == 0) {
            TextView tv = new TextView(this);
            tv.setText("아직 받은 아이콘이 없습니다. 길안내를 한 번 실행하면 여기에 모입니다.");
            tv.setTextSize(15.0f);
            list.addView(tv);
        }
        new AlertDialog.Builder(this)
                .setTitle("틀린 방향을 눌러 고치세요")
                .setView(sv)
                .setPositiveButton("닫기", null)
                .show();
    }

    private void choose(final String key, final Button button) {
        final Turn[] turns = Turn.values();
        String[] labels = new String[turns.length];
        for (int i = 0; i < turns.length; i++) {
            labels[i] = turns[i].label;
        }
        new AlertDialog.Builder(this).setItems(labels, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                MainActivity.this.prefs.teach(key, turns[which]);
                button.setText(turns[which].label + " (직접 지정)");
            }
        }).show();
    }

    private static Bitmap thumb(String key) {
        boolean[] bits = IconClassifier.fromKey(key);
        int[] px = new int[bits.length];
        for (int i = 0; i < px.length; i++) {
            px[i] = bits[i] ? -1 : -14536640;
        }
        return Bitmap.createBitmap(px, 24, 24, Bitmap.Config.ARGB_8888);
    }

    private void share() {
        StringBuilder sb = new StringBuilder("[네온 HUD 진단]\n");
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", Android ").append(Build.VERSION.RELEASE).append('\n');
        sb.append("알림 접근: ").append(hasAccess())
                .append(", 화면 읽기: ").append(hasScreen()).append('/').append(ScreenReaderService.running)
                .append(", 전송: ").append(NaviState.castStatus).append('\n');
        sb.append("WRITE_SECURE_SETTINGS: ").append(AccessibilityAutoHelper.hasWriteSecureSettings(this))
                .append(", BT 자동: ").append(this.prefs.btAutoEnabled())
                .append(", 대상: ").append(this.prefs.btTargetSummary())
                .append("\n최근 BT: ").append(this.prefs.lastBtEvent())
                .append("\n네트워크:\n");
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    if (ia.getBroadcast() != null) {
                        sb.append("  ").append(ni.getName()).append(' ').append(ia.getAddress().getHostAddress()).append('\n');
                    }
                }
            }
        } catch (IOException e) {
            sb.append("  ").append(e).append('\n');
        }
        sb.append("\n마지막 화면:\n").append(NaviState.lastScreen).append('\n');
        sb.append("\n마지막 네이버 알림:\n").append(NaviState.lastRaw).append("\n\n기록:\n").append(NaviState.logText());
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sb.toString()), "진단 내용 공유"));
    }

    private LinearLayout column(LinearLayout parent) {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(18), px(18), px(18), px(18));
        sv.addView(col);
        parent.addView(sv, new LinearLayout.LayoutParams(0, -1, 1.0f));
        return col;
    }

    private int px(int dpVal) {
        return Math.round(dpVal * this.dp);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void head(String title) {
        text(title, 17, PanelReader.CYAN, 24);
    }

    private TextView text(String s, int sp, int color, int topDp) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setLineSpacing(0.0f, 1.15f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(topDp);
        lp.bottomMargin = px(6);
        this.root.addView(tv, lp);
        return tv;
    }

    private Button button(String label, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16.0f);
        b.setTextColor(-1);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(-14997709);
        bg.setCornerRadius(px(10));
        b.setBackground(bg);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(52));
        lp.topMargin = px(6);
        this.root.addView(b, lp);
        return b;
    }
}
