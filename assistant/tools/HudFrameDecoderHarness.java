package cn.sinjet.hudbridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class HudFrameDecoderHarness {
    private static byte[] frame(byte... payload) {
        byte[] out = new byte[payload.length + 4];
        out[0] = (byte) 0xFF;
        out[1] = 0x55;
        out[2] = (byte) payload.length;
        System.arraycopy(payload, 0, out, 3, payload.length);
        int sum = payload.length;
        for (byte item : payload) sum += item & 0xFF;
        out[out.length - 1] = (byte) sum;
        return out;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<byte[]> decoded = new ArrayList<>();
        HudFrameDecoder decoder = new HudFrameDecoder(decoded::add);
        byte[] initAck = frame((byte) 0x03, (byte) 0x00, (byte) 0x01);
        decoder.feed(Arrays.copyOfRange(initAck, 0, 4));
        require(decoded.isEmpty(), "fragment must wait for remaining bytes");
        decoder.feed(Arrays.copyOfRange(initAck, 4, initAck.length));
        require(decoded.size() == 1 && decoded.get(0)[0] == 0x03,
                "fragmented vehicle response should decode");

        byte[] meter = frame((byte) 0x03, (byte) 0x10, (byte) 0x00, (byte) 0x01);
        byte[] body = frame((byte) 0x03, (byte) 0x06, (byte) 0x00, (byte) 0x00, (byte) 0x41);
        byte[] joined = new byte[meter.length + body.length + 2];
        joined[0] = 0x12;
        joined[1] = 0x34;
        System.arraycopy(meter, 0, joined, 2, meter.length);
        System.arraycopy(body, 0, joined, 2 + meter.length, body.length);
        decoder.feed(joined);
        require(decoded.size() == 3, "noise plus concatenated frames should decode twice");
        require((decoded.get(1)[1] & 0xFF) == 0x10, "meter command should remain intact");
        require((decoded.get(2)[1] & 0xFF) == 0x06, "body command should remain intact");

        byte[] damaged = frame((byte) 0x03, (byte) 0x1A, (byte) 0x00);
        damaged[damaged.length - 1]++;
        decoder.feed(damaged);
        require(decoded.size() == 3, "invalid checksum must be rejected");
        System.out.println("HUD receive frame decoder: PASS");
    }
}
