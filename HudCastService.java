package com.neonhud.navi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class HudCastService extends Service implements LocationListener, CastServer.Listener {
    private static final String CHANNEL = "cast";
    private static final String STOP = "stop";
    public static volatile boolean running;
    private Handler handler;
    private Location lastFix;
    private WifiManager.MulticastLock multicast;
    private Prefs prefs;
    private CastServer server;
    private HandlerThread thread;
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private final Bitmap frame = Bitmap.createBitmap(CastServer.WIDTH, CastServer.HEIGHT, Bitmap.Config.ARGB_8888);
    private final Canvas canvas = new Canvas(this.frame);
    private final FrameSource source = new FrameSource();
    private final ByteArrayOutputStream jpeg = new ByteArrayOutputStream(65536);

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !STOP.equals(intent.getAction())) {
            startForeground(1, notification());
            if (this.server == null) {
                begin();
            }
        } else {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private void begin() {
        this.prefs = new Prefs(this);
        int fps = this.prefs.fps();
        this.server = new CastServer(fps, this);
        try {
            this.server.start();
            running = true;
            NaviState.castStatus = "HUD를 기다리는 중";
            NaviState.log("전송 시작 (" + fps + "fps)");
            Context appCtx = getApplicationContext();
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                this.wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "neonhud:cast");
                this.wake.acquire();
            }
            WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                this.multicast = wm.createMulticastLock("neonhud");
                this.multicast.acquire();
                this.wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "neonhud");
                this.wifi.acquire();
            }
            if (checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0) {
                try {
                    LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
                    if (lm != null) {
                        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0.0f, this, Looper.getMainLooper());
                    }
                } catch (RuntimeException e) {
                    NaviState.log("GPS 사용 불가: " + e.getMessage());
                }
            }
            this.thread = new HandlerThread("hud-render");
            this.thread.start();
            this.handler = new Handler(this.thread.getLooper());
            final long interval = 1000L / fps;
            this.handler.post(new Runnable() {
                @Override
                public void run() {
                    long nextAt = SystemClock.uptimeMillis() + interval;
                    CastServer castServer = HudCastService.this.server;
                    if (castServer != null) {
                        if (castServer.isConnected()) {
                            HudCastService.this.render(castServer);
                        }
                        HudCastService.this.handler.postAtTime(this, nextAt);
                    }
                }
            });
        } catch (IOException e) {
            this.server = null;
            NaviState.castStatus = "시작 실패: 키빅 앱이 이미 화면을 보내는 중입니다. 키빅 앱의 미러링을 끄고 다시 시작하세요.";
            NaviState.log("전송 시작 실패: " + e.getMessage());
            stopSelf();
        }
    }

    private void render(CastServer castServer) {
        this.source.draw(this.canvas, CastServer.WIDTH, CastServer.HEIGHT, this.prefs.color());
        this.jpeg.reset();
        this.frame.compress(Bitmap.CompressFormat.JPEG, 85, this.jpeg);
        castServer.submit(this.jpeg.toByteArray());
    }

    @Override
    public void onCastLog(String str) {
        NaviState.log(str);
        CastServer castServer = this.server;
        if (castServer != null && castServer.isConnected()) {
            str = "HUD에 전송 중";
        } else if (!str.startsWith("HUD 발견")) {
            str = "HUD를 기다리는 중";
        }
        NaviState.castStatus = str;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (this.server != null) {
            NaviState.log("전송 종료 (보낸 화면 " + this.server.framesSent + "장)");
            NaviState.castStatus = "꺼짐";
            CastServer castServer = this.server;
            this.server = null;
            castServer.stop();
        }
        if (this.thread != null) {
            this.thread.quitSafely();
        }
        if (this.wake != null && this.wake.isHeld()) {
            this.wake.release();
        }
        if (this.multicast != null && this.multicast.isHeld()) {
            this.multicast.release();
        }
        if (this.wifi != null && this.wifi.isHeld()) {
            this.wifi.release();
        }
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                lm.removeUpdates(this);
            }
        } catch (RuntimeException ignored) {
        }
        NaviState.camera = null;
        super.onDestroy();
    }

    private Notification notification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "HUD 전송", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE
        );
        PendingIntent stopPi = PendingIntent.getService(
                this, 1, new Intent(this, HudCastService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
        );
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle("HUD로 화면을 보내는 중")
                .setContentText("네이버지도를 그대로 쓰시면 됩니다")
                .setContentIntent(contentPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder((Icon) null, "전송 끄기", stopPi).build())
                .build();
    }

    @Override
    public void onLocationChanged(Location location) {
        long now = SystemClock.elapsedRealtime();
        float speed = location.getSpeed();
        if (!location.hasSpeed() && this.lastFix != null) {
            float dt = (location.getElapsedRealtimeNanos() - this.lastFix.getElapsedRealtimeNanos()) / 1.0E9f;
            if (dt > 0.2f) {
                speed = location.distanceTo(this.lastFix) / dt;
            }
        }
        this.lastFix = location;
        int kmh = Math.round(speed * 3.6f);
        if (kmh < 3) {
            kmh = 0;
        }
        NaviState.speedKmh = kmh;
        NaviState.speedAt = now;
    }

    @Override
    @Deprecated
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
    }
}
