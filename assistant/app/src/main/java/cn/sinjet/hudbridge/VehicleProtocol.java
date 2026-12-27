package cn.sinjet.hudbridge;

/** Channel 0x03 commands mirrored from the original Sinjet car assistant. */
final class VehicleProtocol {
    private VehicleProtocol() {}

    static byte[] init() { return command(0x00, 0x01); }
    static byte[] connectEcu() { return command(0x02, 0x00); }
    static byte[] heartbeat() { return command(0xAA, 0x00); }
    static byte[] appPage(int page) { return command(0x0D, page); }

    private static byte[] command(int command, int value) {
        byte[] payload = {(byte) 0x03, (byte) command, (byte) value};
        byte[] frame = new byte[payload.length + 4];
        frame[0] = (byte) 0xFF;
        frame[1] = 0x55;
        frame[2] = (byte) payload.length;
        System.arraycopy(payload, 0, frame, 3, payload.length);
        int checksum = frame[2] & 0xFF;
        for (byte item : payload) checksum += item & 0xFF;
        frame[frame.length - 1] = (byte) checksum;
        return frame;
    }
}
