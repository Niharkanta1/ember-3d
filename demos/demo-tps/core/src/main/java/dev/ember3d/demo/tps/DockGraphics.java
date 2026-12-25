package dev.ember3d.demo.tps;

import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Renderer;
import dev.ember3d.save.SaveData;

/**
 * What the player may change of the picture, while playing (F3-164). A level sets everything; what is chosen afterwards
 * counts until the next level.
 */
final class DockGraphics {

    private static final String LEVEL = "dock.level";
    private static final String SAMPLES = "dock.samples";
    private static final String SHADOWS = "dock.shadows";
    private static final String OCCLUSION = "dock.occlusion";
    private static final String MOTION = "dock.motionBlur";
    private static final String STOPS = "dock.brightness";
    private static final String VIEW = "dock.fieldOfView";
    /** Steps of a third of a stop. */
    static final int MOST_STEPS = 6;
    static final int LEAST_VIEW = 50;
    static final int MOST_VIEW = 85;

    GraphicsLevel level;
    int samples;
    /** 0 none, 1 simple, 2 fine. */
    int shadows;
    int occlusion;
    boolean motionBlur;
    int brightness;
    int view = 60;

    private DockGraphics(GraphicsLevel level) {
        choose(level);
    }

    /** What was kept, or the device's level as it is. */
    static DockGraphics read(SaveData store, GraphicsLevel device) {
        GraphicsLevel kept = device;
        String name = store.getString(LEVEL, "");
        for (GraphicsLevel l : GraphicsLevel.values()) {
            kept = l.name().equals(name) ? l : kept;
        }
        DockGraphics g = new DockGraphics(kept);
        int samples = store.getInt(SAMPLES, g.samples);
        g.samples = samples == 1 || samples == 2 || samples == 4 ? samples : g.samples;
        g.shadows = clamp(store.getInt(SHADOWS, g.shadows), 0, 2);
        g.occlusion = clamp(store.getInt(OCCLUSION, g.occlusion), 0, 2);
        g.motionBlur = store.getBool(MOTION, g.motionBlur);
        g.brightness = clamp(store.getInt(STOPS, 0), -MOST_STEPS, MOST_STEPS);
        g.view = clamp(store.getInt(VIEW, g.view), LEAST_VIEW, MOST_VIEW);
        return g;
    }

    private static int clamp(int v, int least, int most) {
        return Math.max(least, Math.min(most, v));
    }

    void write(SaveData store) {
        store.set(LEVEL, level.name()).set(SAMPLES, samples).set(SHADOWS, shadows).set(OCCLUSION, occlusion)
                .set(MOTION, motionBlur).set(STOPS, brightness).set(VIEW, view);
    }

    /** A level with its own values for everything. */
    void choose(GraphicsLevel to) {
        level = to;
        GraphicsSettings s = GraphicsSettings.of(to, dev.ember3d.render.QualityTier.SEMIREALISTIC);
        samples = s.samples;
        shadows = to == GraphicsLevel.LOW ? 1 : 2;
        occlusion = s.occlusion;
        motionBlur = s.motionBlur;
    }

    void nextLevel() {
        GraphicsLevel[] all = GraphicsLevel.values();
        choose(all[(level.ordinal() + 1) % all.length]);
    }

    void nextSamples() {
        samples = samples == 4 ? 1 : samples * 2;
    }

    void nextShadows() {
        shadows = (shadows + 1) % 3;
    }

    void nextOcclusion() {
        occlusion = (occlusion + 1) % 3;
    }

    /** Writes it into the settings of its level. */
    void fill(GraphicsSettings s) {
        s.samples = samples;
        s.occlusion = occlusion;
        s.motionBlur = motionBlur;
        if (shadows == 0) {
            s.shadowMapSize = 0;
            s.spotShadows = 0;
            s.pointShadows = 0;
        } else if (shadows == 1) {
            s.shadowMapSize = Math.min(s.shadowMapSize, 1024);
            s.cascades = Math.min(s.cascades, 2);
            s.spotShadows = Math.min(s.spotShadows, 1);
            s.pointShadows = 0;
        }
    }

    void apply(Renderer renderer) {
        renderer.setGraphicsLevel(level);   // its own values first
        GraphicsSettings s = renderer.graphics();
        s.reset();
        fill(s);
        renderer.setGraphicsLevel(level);
    }

    /** How much brighter the player wants it. */
    float stops() {
        return brightness / 3f;
    }
}
