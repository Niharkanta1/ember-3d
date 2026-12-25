package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g3d.Attribute;

/**
 * Low fog, fog in the sky's colour, soft shadow edges and shadows that fade (F3-073). It is in the environment only
 * while one of them is on; {@link #bits} says which, and every combination is a shader variant of its own.
 */
final class ExtrasAttribute extends Attribute {

    static final String ALIAS = "emberExtras";
    static final long TYPE = register(ALIAS);

    static final int LOW_FOG = 1;
    static final int FOG_SKY = 2;
    static final int FOG_PICTURES = 4;
    static final int SHADOW_FADE = 8;
    /** Times the softness, 1 or 2. */
    static final int SOFTNESS = 16;
    /** The ground shade is on (F3-147). */
    static final int GROUND_SHADE = 64;

    /** Light and reflections from the surroundings (F3-154). */
    static final int SURROUNDINGS = 128;

    /** Lamps come in lists (F3-156) and may cast shadows (F3-155). */
    static final int SHADOW_MAPS = 256;
    /** The sun's shadow comes from {@link ShadowMaps}. */
    static final int CASCADES = 512;
    /** Lit fog lies over everything (F3-166). */
    static final int LIT_FOG = 1024;
    /** Clouds shade the first directional light (F3-166). */
    static final int CLOUD_SHADOWS = 2048;
    /** There is a first pass, for occlusion and contact shadows (F3-157). */
    static final int OCCLUSION = 4096;

    /** On LOW_POLY (F3-167): the sky's small cube is all the surroundings there are. */
    static final int SMALL_SKY = 8192;
    /** On LOW_POLY: lamps come in lists. */
    static final int LAMP_LISTS = 16384;
    /** On LOW_POLY: one spot light has a shadow. */
    static final int LAMP_SHADOW = 32768;

    /** Pictures the fog reads; with fewer in the sky the rest have weight 0, so a blend compiles nothing. */
    static final int FOG_PICTURE_COUNT = 2;

    int bits;
    /** Low fog: its lower edge, 1 / its thickness in metres, and how much it takes away in a metre of full fog. */
    float lowBottom;
    float lowSlope;
    float lowStrength;
    /** As it looks on the screen; alpha is how much of the sky's colour replaces it. */
    final Color lowColor = new Color();
    /** How much of the sky's colour the distance fog has. */
    float fogSky;
    float shadowStrength = 1f;

    ExtrasAttribute() {
        super(TYPE);
    }

    private ExtrasAttribute(ExtrasAttribute o) {
        super(TYPE);
        bits = o.bits;
        lowBottom = o.lowBottom;
        lowSlope = o.lowSlope;
        lowStrength = o.lowStrength;
        lowColor.set(o.lowColor);
        fogSky = o.fogSky;
        shadowStrength = o.shadowStrength;
    }

    /** The defines of the variant. */
    static String defines(int bits) {
        StringBuilder b = new StringBuilder();
        if ((bits & LOW_FOG) != 0) {
            b.append("#define emberLowFogFlag\n");
        }
        if ((bits & FOG_SKY) != 0) {
            b.append("#define emberFogSkyFlag\n#define EMBER_SKY_PICTURES ")
                    .append((bits & FOG_PICTURES) != 0 ? FOG_PICTURE_COUNT : 0).append('\n');
        }
        if ((bits & SHADOW_FADE) != 0) {
            b.append("#define emberShadowFadeFlag\n");
        }
        int softness = bits / SOFTNESS & 3;
        if (softness > 0) {
            b.append("#define EMBER_SHADOW_SOFTNESS ").append(softness).append('\n');
        }
        if ((bits & SURROUNDINGS) != 0) {
            b.append("#define emberSurroundingsFlag\n");
        }
        if ((bits & SMALL_SKY) != 0) {
            b.append("#define emberSmallSkyFlag\n");
        }
        if ((bits & LAMP_LISTS) != 0) {
            b.append("#define emberLampsFlag\n#define EMBER_FEW_LAMPS ").append(LampLists.FEW).append('\n');
        }
        if ((bits & LAMP_SHADOW) != 0) {
            b.append("#define emberShadowMapsFlag\n#define EMBER_LAMP_MAPS ").append(ShadowMaps.SMALL_LAMPS).append('\n');
        }
        if ((bits & SHADOW_MAPS) != 0) {
            b.append("#define emberShadowMapsFlag\n#define emberLampsFlag\n");
        }
        if ((bits & CASCADES) != 0) {
            b.append("#define emberCascadesFlag\n#define shadowMapFlag\n");
        }
        if ((bits & LIT_FOG) != 0) {
            b.append("#define emberLitFogFlag\n");
        }
        if ((bits & CLOUD_SHADOWS) != 0) {
            b.append("#define emberCloudShadowFlag\n");
        }
        if ((bits & OCCLUSION) != 0) {
            b.append("#define emberOcclusionFlag\n");
        }
        if ((bits & GROUND_SHADE) != 0) {
            b.append("#define emberGroundShadeFlag\n");
        }
        return b.toString();
    }

    /**
     * What low fog takes away in a metre, for an amount that it hides in 10 metres.
     */
    static float strength(float amount) {
        return (float) -Math.log(1f - Math.min(0.999f, Math.max(0f, amount))) / 10f;
    }

    /** The part hidden by low fog, as {@code fog.glsl} works it out: 0 nothing, 1 all. Heights and distance in metres. */
    static float lowFog(float eye, float point, float distance, float top, float bottom, float amount) {
        float a = (eye - bottom) / (top - bottom);
        float b = (point - bottom) / (top - bottom);
        float mean = Math.abs(b - a) < 0.001f ? Math.max(0f, Math.min(1f, 1f - (a + b) * 0.5f))
                : (sum(b) - sum(a)) / (b - a);
        return 1f - (float) Math.exp(-strength(amount) * mean * distance);
    }

    /** The thickness added up from the lower edge to {@code h}, where 1 is the upper edge. */
    private static float sum(float h) {
        float in = Math.max(0f, Math.min(1f, h));
        return Math.min(h, 0f) + in - 0.5f * in * in;
    }

    @Override
    public Attribute copy() {
        return new ExtrasAttribute(this);
    }

    @Override
    public int compareTo(Attribute other) {
        return type != other.type ? Long.compare(type, other.type) : Integer.compare(bits, ((ExtrasAttribute) other).bits);
    }
}
