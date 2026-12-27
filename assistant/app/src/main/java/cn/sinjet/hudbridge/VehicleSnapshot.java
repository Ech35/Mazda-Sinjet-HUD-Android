package cn.sinjet.hudbridge;

/** Immutable dashboard state decoded from HUD channel 0x03. */
final class VehicleSnapshot {
    static final int UNKNOWN = -1;

    final long meterUpdatedAt;
    final long bodyUpdatedAt;
    final int speedKph;
    final int rpm;
    final int coolantCelsius;
    final int fuelPercent;
    final int mileageKm;
    final int voltageMillivolts;
    final int gearCode;
    final int gearNumber;
    final int doorMask;
    final int handBrake;
    final int seatBelt;

    private VehicleSnapshot(Builder value) {
        meterUpdatedAt = value.meterUpdatedAt;
        bodyUpdatedAt = value.bodyUpdatedAt;
        speedKph = value.speedKph;
        rpm = value.rpm;
        coolantCelsius = value.coolantCelsius;
        fuelPercent = value.fuelPercent;
        mileageKm = value.mileageKm;
        voltageMillivolts = value.voltageMillivolts;
        gearCode = value.gearCode;
        gearNumber = value.gearNumber;
        doorMask = value.doorMask;
        handBrake = value.handBrake;
        seatBelt = value.seatBelt;
    }

    static VehicleSnapshot empty() {
        return new Builder().build();
    }

    static Builder from(VehicleSnapshot source) {
        return new Builder(source);
    }

    String gearText() {
        switch (gearCode) {
            case 1: return "P";
            case 2: return "R";
            case 3: return "N";
            case 4: return gearNumber > 0 ? "D" + gearNumber : "D";
            case 5: return "S";
            case 6: return gearNumber > 0 ? "M" + gearNumber : "M";
            case 9: return gearNumber > 0 ? "L" + gearNumber : "L";
            default: return "—";
        }
    }

    static final class Builder {
        long meterUpdatedAt;
        long bodyUpdatedAt;
        int speedKph = UNKNOWN;
        int rpm = UNKNOWN;
        int coolantCelsius = UNKNOWN;
        int fuelPercent = UNKNOWN;
        int mileageKm = UNKNOWN;
        int voltageMillivolts = UNKNOWN;
        int gearCode = UNKNOWN;
        int gearNumber = UNKNOWN;
        int doorMask = UNKNOWN;
        int handBrake = UNKNOWN;
        int seatBelt = UNKNOWN;

        Builder() {}

        Builder(VehicleSnapshot source) {
            meterUpdatedAt = source.meterUpdatedAt;
            bodyUpdatedAt = source.bodyUpdatedAt;
            speedKph = source.speedKph;
            rpm = source.rpm;
            coolantCelsius = source.coolantCelsius;
            fuelPercent = source.fuelPercent;
            mileageKm = source.mileageKm;
            voltageMillivolts = source.voltageMillivolts;
            gearCode = source.gearCode;
            gearNumber = source.gearNumber;
            doorMask = source.doorMask;
            handBrake = source.handBrake;
            seatBelt = source.seatBelt;
        }

        VehicleSnapshot build() { return new VehicleSnapshot(this); }
    }
}
