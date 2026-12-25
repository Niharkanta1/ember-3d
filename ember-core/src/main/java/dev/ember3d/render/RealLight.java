package dev.ember3d.render;

/** Lights by the numbers on a lamp's box (F3-156): an intensity of 1 stands for 10 candela, or 10 lux of a sun. */
final class RealLight {

    private static final float UNIT = 10f;
    /** Where a lamp's light is this weak, its range ends: as for a new {@link PointLight}. */
    private static final float WEAKEST = 0.1f;

    private RealLight() {
    }

    /** @param sphere the part of all directions the light goes to, in steradians */
    static float intensity(float lumens, double sphere) {
        if (!(lumens >= 0f) || lumens == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("lumens must be 0 or more, got " + lumens);
        }
        return (float) (lumens / sphere) / UNIT;
    }

    static float ofLux(float lux) {
        if (!(lux >= 0f) || lux == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("lux must be 0 or more, got " + lux);
        }
        return lux / UNIT;
    }

    static float range(float intensity) {
        return Math.max(1f, (float) Math.sqrt(Math.max(0f, intensity / WEAKEST - 1f)));
    }
}
