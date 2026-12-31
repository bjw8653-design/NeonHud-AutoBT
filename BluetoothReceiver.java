package com.neonhud.navi;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

public final class BluetoothReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) {
            return;
        }
        Prefs prefs = new Prefs(context);
        if (!prefs.btAutoEnabled()) {
            return;
        }
        Set<String> targets = prefs.btTargetAddresses();
        if (targets.isEmpty()) {
            return;
        }
        String action = intent.getAction();
        String now = new SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(new Date());

        if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                if (AccessibilityAutoHelper.isAccessibilityEnabled(context)) {
                    boolean ok = AccessibilityAutoHelper.setAccessibilityEnabled(context, false);
                    String msg = now + " BT 꺼짐 → 접근성 " + (ok ? "OFF" : "OFF 실패(권한 확인)");
                    prefs.setLastBtEvent(msg);
                    NaviState.log("BT 자동: " + msg);
                }
            }
            return;
        }

        boolean isConnect = BluetoothDevice.ACTION_ACL_CONNECTED.equals(action);
        boolean isDisconnect = BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action);
        if (!isConnect && !isDisconnect) {
            return;
        }

        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null) {
            return;
        }

        String address = null;
        String name = null;
        try {
            address = device.getAddress();
        } catch (SecurityException e) {
            String msg = now + " 블루투스 권한 없음(BLUETOOTH_CONNECT)";
            prefs.setLastBtEvent(msg);
            NaviState.log("BT 자동: " + msg);
            return;
        }
        if (address == null || !targets.contains(address)) {
            return;
        }
        try {
            name = device.getName();
        } catch (SecurityException ignored) {
        }
        if (name == null || name.trim().isEmpty()) {
            name = prefs.btTargetName(address);
        }

        boolean ok = AccessibilityAutoHelper.setAccessibilityEnabled(context, isConnect);
        String event = now + " " + (isConnect ? "연결됨" : "끊김") + ": " + name
                + " → 접근성 " + (isConnect ? "ON" : "OFF") + (ok ? "" : " 실패(권한 확인)");
        prefs.setLastBtEvent(event);
        NaviState.log("BT 자동: " + event);
    }
}
