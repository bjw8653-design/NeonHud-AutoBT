package com.neonhud.navi;

import java.io.IOException;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.Collections;
import java.util.Iterator;

public final class CastServer {
    static final int CHUNK = 1402;
    public static final int DISCOVERY_PORT = 15320;
    static final int HEADER = 32;
    public static final int HEIGHT = 240;
    private static final byte[] HELLO = {75, 86, 77, 74, 80, 69, 71, 47, 49, 46, 48};
    public static final int STREAM_PORT = 15330;
    public static final int WIDTH = 480;
    private volatile Socket client;
    private final int fps;
    public volatile long framesSent;
    private byte[] latest;
    private long latestId;
    private final Listener listener;
    private final Object lock = new Object();
    private volatile boolean running;
    private ServerSocket tcp;
    private DatagramSocket udp;

    public interface Listener {
        void onCastLog(String str);
    }

    public CastServer(int fps, Listener listener) {
        this.fps = fps;
        this.listener = listener;
    }

    public boolean isConnected() {
        return this.client != null;
    }

    public void start() throws IOException {
        try {
            this.udp = new DatagramSocket((SocketAddress) null);
            this.udp.setReuseAddress(true);
            this.udp.bind(new InetSocketAddress(DISCOVERY_PORT));
            this.tcp = new ServerSocket();
            this.tcp.setReuseAddress(true);
            this.tcp.bind(new InetSocketAddress(STREAM_PORT), 1);
            this.running = true;
            new Thread("hud-discovery") {
                @Override
                public void run() {
                    CastServer.this.discover();
                }
            }.start();
            new Thread("hud-accept") {
                @Override
                public void run() {
                    CastServer.this.accept();
                }
            }.start();
        } catch (IOException e) {
            stop();
            throw e;
        }
    }

    public void stop() {
        this.running = false;
        if (this.udp != null) {
            this.udp.close();
        }
        try {
            if (this.tcp != null) {
                this.tcp.close();
            }
        } catch (IOException ignored) {
        }
        close(this.client);
        this.client = null;
        synchronized (this.lock) {
            this.lock.notifyAll();
        }
    }

    public void submit(byte[] data) {
        synchronized (this.lock) {
            this.latest = data;
            this.latestId++;
            this.lock.notifyAll();
        }
    }

    private void discover() {
        byte[] buf = new byte[1500];
        String lastHost = "";
        while (this.running) {
            try {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                this.udp.receive(packet);
                if (isHello(buf, packet.getLength())) {
                    String localIp = localAddressFor(packet.getAddress());
                    if (localIp != null) {
                        byte[] replyBytes = reply(localIp, this.fps);
                        this.udp.send(new DatagramPacket(replyBytes, replyBytes.length, packet.getSocketAddress()));
                        String host = packet.getAddress().getHostAddress();
                        if (!host.equals(lastHost)) {
                            lastHost = host;
                            this.listener.onCastLog("HUD 발견: " + host + " → 내 주소 " + localIp);
                        }
                    }
                }
            } catch (IOException e) {
                if (!this.running) {
                    return;
                }
                this.listener.onCastLog("탐색 오류: " + e.getMessage());
                pause(500L);
            }
        }
    }

    private void accept() {
        while (this.running) {
            try {
                final Socket sock = this.tcp.accept();
                sock.setTcpNoDelay(true);
                sock.setSendBufferSize(65536);
                close(this.client);
                this.client = sock;
                this.listener.onCastLog("HUD 연결됨: " + sock.getInetAddress().getHostAddress());
                new Thread("hud-stream") {
                    @Override
                    public void run() {
                        CastServer.this.stream(sock);
                    }
                }.start();
            } catch (IOException e) {
                if (!this.running) {
                    return;
                }
                this.listener.onCastLog("접속 오류: " + e.getMessage());
                pause(500L);
            }
        }
    }

    private void stream(Socket socket) {
        byte[] data;
        long lastSentId = -1;
        try {
            OutputStream outputStream = socket.getOutputStream();
            while (this.running && this.client == socket) {
                synchronized (this.lock) {
                    if (this.latest == null || this.latestId == lastSentId) {
                        this.lock.wait(1000L);
                    }
                    data = this.latest;
                    lastSentId = this.latestId;
                }
                if (data != null && this.running) {
                    outputStream.write(packetize(data));
                    this.framesSent++;
                }
            }
        } catch (IOException e) {
            if (this.running && this.client == socket) {
                this.listener.onCastLog("HUD 연결 끊김: " + e.getMessage());
            }
        } catch (InterruptedException ignored) {
        } finally {
            close(socket);
            if (this.client == socket) {
                this.client = null;
            }
        }
    }

    static byte[] packetize(byte[] data) {
        int chunks = ((data.length + CHUNK) - 1) / CHUNK;
        byte[] out = new byte[data.length + (chunks * HEADER)];
        int offset = 0;
        for (int i = 0; i < chunks; i++) {
            int srcPos = i * CHUNK;
            int len = Math.min(CHUNK, data.length - srcPos);
            int xor = 0;
            for (int j = 0; j < len; j++) {
                xor ^= data[srcPos + j] & 255;
            }
            out[offset] = 62;
            out[offset + 1] = 70;
            out[offset + 2] = 43;
            out[offset + 3] = -34;
            out[offset + 10] = (byte) (len >> 8);
            out[offset + 11] = (byte) len;
            out[offset + 12] = (byte) (i >> 8);
            out[offset + 13] = (byte) i;
            out[offset + 14] = (byte) (chunks >> 8);
            out[offset + 15] = (byte) chunks;
            out[offset + 20] = (byte) xor;
            System.arraycopy(data, srcPos, out, offset + HEADER, len);
            offset += len + HEADER;
        }
        return out;
    }

    static byte[] reply(String ip, int fps) {
        String json = "{\"streamType\":\"tcp\", \"streamURL\":\"\", \"ip\":\"" + ip + "\", \"port\":" + STREAM_PORT + ", \"fps\":" + fps + ", \"timeout\":30}\u0000";
        byte[] out = new byte[json.length()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) json.charAt(i);
        }
        return out;
    }

    private static boolean isHello(byte[] buf, int len) {
        if (len < HELLO.length) {
            return false;
        }
        for (int i = 0; i < HELLO.length; i++) {
            if (buf[i] != HELLO[i]) {
                return false;
            }
        }
        return true;
    }

    private static String localAddressFor(InetAddress target) {
        try {
            byte[] targetBytes = target.getAddress();
            Iterator<NetworkInterface> it = Collections.list(NetworkInterface.getNetworkInterfaces()).iterator();
            while (it.hasNext()) {
                for (InterfaceAddress ifAddr : it.next().getInterfaceAddresses()) {
                    if ((ifAddr.getAddress() instanceof Inet4Address) && targetBytes.length == 4) {
                        byte[] localBytes = ifAddr.getAddress().getAddress();
                        short prefix = ifAddr.getNetworkPrefixLength();
                        boolean match = prefix > 0;
                        for (int i = 0; i < prefix && match; i++) {
                            int mask = 128 >> (i % 8);
                            match = (localBytes[i / 8] & mask) == (targetBytes[i / 8] & mask);
                        }
                        if (match) {
                            return ifAddr.getAddress().getHostAddress();
                        }
                    }
                }
            }
            DatagramSocket probe = new DatagramSocket();
            try {
                probe.connect(target, DISCOVERY_PORT);
                return probe.getLocalAddress().getHostAddress();
            } finally {
                probe.close();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static void close(Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
