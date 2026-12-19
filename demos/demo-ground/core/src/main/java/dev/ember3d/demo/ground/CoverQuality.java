package dev.ember3d.demo.ground;

import dev.ember3d.kit.procgen.CoverPlanner;
import dev.ember3d.render.Material;
import java.util.Set;

/**
 * How much ground cover the demo draws (F3-080): on a phone half the grass, short grass only, gone 18 m from the
 * camera; on a desktop all of it to 40 m. A stand-in for the quality tiers of F3-083, which will choose this.
 *
 * @param grassDensity the share of each grass kind planted, 0 to 1
 * @param grassKinds the grass kinds planted; null for all
 * @param fadeStart where grass starts to shrink into the ground, in metres from the camera
 * @param fadeEnd where it is gone
 */
record CoverQuality(float grassDensity, Set<String> grassKinds, float fadeStart, float fadeEnd) {

    static final CoverQuality PHONE = new CoverQuality(0.5f, Set.of("short"), 12f, 18f);
    static final CoverQuality DESKTOP = new CoverQuality(1f, null, 30f, 40f);

    static CoverQuality of(boolean phone) {
        return phone ? PHONE : DESKTOP;
    }

    /** Sets the planner's density and kinds, and the grass material's fade. */
    void apply(CoverPlanner planner, Material grass) {
        planner.setGrassDensity(grassDensity);
        planner.setGrassKinds(grassKinds);
        grass.set("fadeStart", fadeStart).set("fadeEnd", fadeEnd);
    }
}
