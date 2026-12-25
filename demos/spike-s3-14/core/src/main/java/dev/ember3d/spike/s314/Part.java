package dev.ember3d.spike.s314;

/** What is switched on; each but {@link #BASE} is measured against the round's {@code BASE}. */
enum Part {
    BASE("as today", 0f),
    TONE("tone mapping at the end of each surface", 0.3f),
    TABLE("colour table", 0.2f),
    FOG("lit fog, worked out in one go", 1f),
    FOG_STEPS("lit fog, 8 steps with the sun's shadow", 1.5f),
    BRIGHT("target brighter than white", 1f),
    LISTS("32 lamps from lists for tiles of the floor", 1.5f),
    LAMP_SHADOW("shadow of one lamp", 1f),
    SKY("light from the sky", 0.5f),
    TOGETHER("all but the fog in steps", 7f);

    final String told;
    final float budget;

    Part(String told, float budget) {
        this.told = told;
        this.budget = budget;
    }

    boolean has(Part other) {
        return this == other || this == TOGETHER && other != FOG_STEPS && other != BASE;
    }
}
