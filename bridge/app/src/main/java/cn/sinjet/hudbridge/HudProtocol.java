package cn.sinjet.hudbridge;

import java.nio.charset.StandardCharsets;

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
        if (road == null || road.isEmpty()) return;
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

    static byte[] pack(byte[] payload) {
        byte[] frame = new byte[payload.length + 5];
        frame[0] = (byte) 0xFF;
        frame[1] = 0x55;
        frame[2] = (byte) (payload.length + 1);
        frame[3] = 0x01;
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
