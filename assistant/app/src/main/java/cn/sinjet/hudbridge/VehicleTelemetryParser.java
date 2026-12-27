package cn.sinjet.hudbridge;

import android.os.SystemClock;

/** Parses the original assistant's public body frame and page-0 meter frame. */
final class VehicleTelemetryParser {
    void reset() {}

    VehicleSnapshot parse(byte[] payload, VehicleSnapshot current) {
        if (payload == null || payload.length < 2 || u(payload[0]) != 0x03) return current;
        int command = u(payload[1]);
        long now = SystemClock.elapsedRealtime();
        switch (command) {
            case 0x06: return parseBody(payload, current, now);
            case 0x10: return parseMeter(payload, current, now);
            default: return current;
        }
    }

    private VehicleSnapshot parseBody(byte[] p, VehicleSnapshot current, long now) {
        if (p.length < 5) return current;
        int flags = u(p[2]);
        int doors = 0;
        if ((flags & 0x01) != 0) doors |= 1;
        if ((flags & 0x02) != 0) doors |= 2;
        if ((flags & 0x04) != 0) doors |= 4;
        if ((flags & 0x08) != 0) doors |= 8;
        if ((flags & 0x20) != 0) doors |= 16;
        int gear = u(p[4]);
        VehicleSnapshot.Builder b = VehicleSnapshot.from(current);
        b.bodyUpdatedAt = now;
        b.doorMask = doors;
        b.handBrake = (flags >> 4) & 1;
        b.seatBelt = (flags >> 7) & 1;
        b.gearCode = (gear >> 4) & 0x0F;
        b.gearNumber = gear & 0x0F;
        return b.build();
    }

    private VehicleSnapshot parseMeter(byte[] p, VehicleSnapshot current, long now) {
        if (p.length < 10) return current;
        VehicleSnapshot.Builder b = VehicleSnapshot.from(current);
        b.meterUpdatedAt = now;
        int voltage = word(p[2], p[3]);
        if (voltage > 0 && voltage != 0xFFFF && voltage <= 20_000) b.voltageMillivolts = voltage;
        int rpm = word(p[4], p[5]) / 4;
        if (rpm >= 0 && rpm <= 8_000) b.rpm = rpm;
        int speed = u(p[6]);
        if (speed <= 240) b.speedKph = speed;
        int temperature = u(p[7]);
        if (temperature != 0xFF) b.coolantCelsius = temperature - 40;
        if (!(p[8] == (byte) 0xFF && p[9] == (byte) 0xFF)) b.mileageKm = word(p[8], p[9]);
        if (p.length > 12 && u(p[12]) < 0xFF) b.fuelPercent = (u(p[12]) * 100) / 255;
        return b.build();
    }

    private static int word(byte high, byte low) { return (u(high) << 8) | u(low); }
    private static int u(byte value) { return value & 0xFF; }
}
