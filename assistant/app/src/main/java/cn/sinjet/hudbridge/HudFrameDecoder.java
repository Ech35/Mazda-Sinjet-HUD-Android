package cn.sinjet.hudbridge;

import java.util.Arrays;

/** Reassembles fragmented or concatenated FF 55 packets from BLE notifications. */
final class HudFrameDecoder {
    interface Listener { void onPayload(byte[] payload); }

    private byte[] buffer = new byte[512];
    private int size;
    private final Listener listener;

    HudFrameDecoder(Listener listener) {
        this.listener = listener;
    }

    void reset() { size = 0; }

    void feed(byte[] value) {
        if (value == null || value.length == 0) return;
        ensureCapacity(size + value.length);
        System.arraycopy(value, 0, buffer, size, value.length);
        size += value.length;
        decodeAvailable();
    }

    private void decodeAvailable() {
        while (size >= 2) {
            int header = findHeader();
            if (header < 0) {
                boolean trailingHeader = buffer[size - 1] == (byte) 0xFF;
                size = trailingHeader ? 1 : 0;
                if (trailingHeader) buffer[0] = (byte) 0xFF;
                return;
            }
            if (header > 0) discard(header);
            if (size < 3) return;
            int payloadLength = buffer[2] & 0xFF;
            if (payloadLength < 1) {
                discard(1);
                continue;
            }
            int totalLength = payloadLength + 4;
            if (size < totalLength) return;
            int checksum = 0;
            for (int i = 2; i < totalLength - 1; i++) checksum += buffer[i] & 0xFF;
            if ((checksum & 0xFF) != (buffer[totalLength - 1] & 0xFF)) {
                discard(1);
                continue;
            }
            byte[] payload = Arrays.copyOfRange(buffer, 3, 3 + payloadLength);
            discard(totalLength);
            listener.onPayload(payload);
        }
    }

    private int findHeader() {
        for (int i = 0; i < size - 1; i++) {
            if (buffer[i] == (byte) 0xFF && buffer[i + 1] == 0x55) return i;
        }
        return -1;
    }

    private void discard(int count) {
        if (count >= size) {
            size = 0;
            return;
        }
        System.arraycopy(buffer, count, buffer, 0, size - count);
        size -= count;
    }

    private void ensureCapacity(int desired) {
        if (desired <= buffer.length) return;
        int capacity = buffer.length;
        while (capacity < desired) capacity *= 2;
        buffer = Arrays.copyOf(buffer, capacity);
    }
}
