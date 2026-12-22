package com.i10.home;

/** Reads ELM327 replies and estimates petrol use. No Android code here, so it can be tested on a PC. */
final class ObdMath {
    static final double LITRES = 1.197, VOLUMETRIC = 0.80, AIR_FUEL = 14.7, PETROL_G_PER_L = 745;

    private ObdMath() { }

    /** Data bytes of a mode 01 reply such as "410C1AF8", or null when the car sent no data. */
    static int[] parse(String reply, String pid, int bytes) {
        if (reply == null) return null;
        String want = "41" + pid;
        for (String line : reply.toUpperCase().split("[\r\n>]+")) {
            String s = line.replaceAll("[^0-9A-Z]", "").replace("SEARCHING", "");
            int at = s.indexOf(want);
            if (at < 0 || s.length() < at + 4 + bytes * 2) continue;
            int[] out = new int[bytes];
            try {
                for (int i = 0; i < bytes; i++) out[i] = Integer.parseInt(s.substring(at + 4 + i * 2, at + 6 + i * 2), 16);
                return out;
            } catch (NumberFormatException ignored) { }
        }
        return null;
    }

    static int rpm(int[] d) { return (d[0] * 256 + d[1]) / 4; }
    static int temp(int[] d) { return d[0] - 40; }
    static double maf(int[] d) { return (d[0] * 256 + d[1]) / 100.0; }

    /** Air flow in grams per second, worked out from manifold pressure when there is no air-flow sensor. */
    static double airFromPressure(int rpm, int kpa, int intakeC) {
        double litresPerSec = rpm / 120.0 * LITRES * VOLUMETRIC;
        return litresPerSec * kpa * 28.97 / (8.314 * (intakeC + 273.15));
    }

    static double litresPerSecond(double airGramsPerSec) { return airGramsPerSec / AIR_FUEL / PETROL_G_PER_L; }
}
