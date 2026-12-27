package cn.sinjet.hudbridge;

import java.util.HexFormat;

/** Offline synthetic payloads. No Android service, BLE device or car is required. */
public final class TelemetryHarness {
    public static void main(String[] args) {
        VehicleTelemetryParser parser = new VehicleTelemetryParser();
        VehicleSnapshot v = parser.parse(HexFormat.of().parseHex("031036B00FA032820064000080"),
                VehicleSnapshot.empty());
        if (v.voltageMillivolts != 14000 || v.rpm != 1000 || v.speedKph != 50 ||
                v.coolantCelsius != 90 || v.mileageKm != 100 || v.fuelPercent != 50)
            throw new AssertionError("meter fields");
        VehicleSnapshot body = parser.parse(HexFormat.of().parseHex("0306000043"), v);
        if (!"D3".equals(body.gearText()) || body.rpm != v.rpm)
            throw new AssertionError("body merge");
        if (parser.parse(new byte[]{3, 16, 0}, body) != body)
            throw new AssertionError("truncated payload");
        VehicleSnapshot stale = parser.parse(HexFormat.of().parseHex("0310FFFFFFFFFFFFFFFFFFFFFF"), body);
        if (stale.rpm != 1000 || stale.voltageMillivolts != 14000 || stale.fuelPercent != 50)
            throw new AssertionError("invalid fields");
        System.out.println("Synthetic HUD vehicle data: PASS");
    }
}
