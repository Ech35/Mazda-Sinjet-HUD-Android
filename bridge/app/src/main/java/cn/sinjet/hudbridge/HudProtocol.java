package cn.sinjet.hudbridge;

import java.nio.charset.StandardCharsets;
import java.util.Calendar;

final class HudProtocol {
    interface Sender {
        void send(byte[] frame);
    }

    private final Sender sender;

    HudProtocol(Sender sender) {
        this.sender = sender;
    }

    void navigationRunning(boolean running) {
        sendPayload(new byte[]{(byte) 0xE0, (byte) (running ? 1 : 0)});
    }

    void turn(int icon, int distanceMeters) {
        sendPayload(new byte[]{
                0x00, (byte) icon,
                (byte) distanceMeters, (byte) (distanceMeters >>> 8),
                (byte) (distanceMeters >>> 16), (byte) (distanceMeters >>> 24)
        });
    }

    void nextRoad(String road) {
        if (road == null || road.isEmpty()) {
            sendPayload(new byte[]{5,0});
            return;
        }
        byte[] text = road.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[text.length + 1];
        payload[0] = 0x05;
        System.arraycopy(text, 0, payload, 1, text.length);
        sendPayload(payload);
    }

    void speedLimit(int distanceMeters, int speedKph) {
        sendPayload(new byte[]{
                0x01,
                (byte) distanceMeters, (byte) (distanceMeters >>> 8),
                (byte) speedKph, (byte) (speedKph >>> 8)
        });
    }

    void camera(int distanceMeters, int present, int type) {
        byte lo = (byte) distanceMeters;
        byte hi = (byte) (distanceMeters >>> 8);
        sendPayload(new byte[]{0x13, lo, hi, (byte) present, (byte) type});
        sendPayload(new byte[]{0x10, lo, hi, (byte) present, (byte) type});
    }

    void lanesSimple(int[] lanes) {
        if (lanes == null) {
            sendPayload(new byte[]{0x11, 0x00});
            return;
        }
        byte[] payload = new byte[lanes.length + 2];
        payload[0] = 0x11;
        payload[1] = (byte) lanes.length;
        for (int i = 0; i < lanes.length; i++) payload[i + 2] = (byte) lanes[i];
        sendPayload(payload);
    }

    void lanesEx(int command, int[] lanes) {
        if (lanes == null) {
            sendPayload(new byte[]{(byte) command});
            return;
        }
        byte[] payload = new byte[lanes.length + 1];
        payload[0] = (byte) command;
        for (int i = 0; i < lanes.length; i++) payload[i + 1] = (byte) lanes[i];
        sendPayload(payload);
    }

    void clearNavigation() {
        navigationRunning(false);
        lanesSimple(null);
        lanesEx(0x12, null);
        lanesEx(0x15, null);
        speedLimit(0, 0);
        camera(0, 0, 0);
    }

    // Navigation 01/02 updates the marker. 34/31 holds the route geometry.
    void strip(byte[] segments) {
        byte[] data = new byte[segments.length+1];
        data[0] = 0x31;
        System.arraycopy(segments,0,data,1,segments.length);
        sender.send(pack(0x34,data));
    }

    void progress(int remaining, int total) {
        byte[] data = {2,0,0,0,0,0,0,0,0};
        for (int i=0;i<4;i++) {
            data[1+i]=(byte)(remaining >>> (8*i));
            data[5+i]=(byte)(total >>> (8*i));
        }
        sendPayload(data);
    }

    void notice(String title, String body) {
        byte[] a=title.getBytes(StandardCharsets.UTF_8), b=body.getBytes(StandardCharsets.UTF_8);
        byte[] data=new byte[4+a.length+b.length];
        data[0]=0x34; data[1]=16; data[2]=(byte)a.length;
        System.arraycopy(a,0,data,3,a.length);
        data[3+a.length]=(byte)b.length;
        System.arraycopy(b,0,data,4+a.length,b.length);
        sender.send(pack(0x34,data));
    }

    // V2 opt-in only. Each slot is a separate replaceable write.
    void bottom(int slot, String value) {
        byte[] text=value.getBytes(StandardCharsets.UTF_8);
        if (slot<0 || slot>2 || text.length>31) throw new IllegalArgumentException();
        byte[] data=new byte[4+text.length];
        data[0]=(byte)0xe2; data[1]=2; data[2]=(byte)slot;
        System.arraycopy(text,0,data,3,text.length);
        sendPayload(data);
    }

    void syncClock(Calendar now) {
        int year=now.get(Calendar.YEAR);
        if (year<2020 || year>2099) return;
        sendPayload(new byte[]{7,(byte)now.get(Calendar.HOUR_OF_DAY),
                (byte)now.get(Calendar.MINUTE),(byte)now.get(Calendar.SECOND),
                (byte)year,(byte)(year>>>8),(byte)(now.get(Calendar.MONTH)+1),
                (byte)now.get(Calendar.DAY_OF_MONTH)});
    }

    static byte[] pack(byte[] payload) { return pack(1,payload); }

    static byte[] pack(int major, byte[] payload) {
        if (payload.length<1 || payload.length>254) throw new IllegalArgumentException("frame length");
        byte[] frame = new byte[payload.length + 5];
        frame[0] = (byte) 0xFF;
        frame[1] = 0x55;
        frame[2] = (byte) (payload.length + 1);
        frame[3] = (byte)major;
        System.arraycopy(payload, 0, frame, 4, payload.length);
        int sum = 0;
        for (int i = 2; i < payload.length + 4; i++) sum += frame[i] & 0xFF;
        frame[frame.length - 1] = (byte) sum;
        return frame;
    }

    private void sendPayload(byte[] payload) {
        sender.send(pack(payload));
    }
}
