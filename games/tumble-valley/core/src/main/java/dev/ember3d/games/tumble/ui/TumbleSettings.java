package dev.ember3d.games.tumble.ui;

import dev.ember3d.kit.physics.AimMode;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.Renderer;
import dev.ember3d.save.SaveData;
import java.util.Arrays;

/**
 * The game's own settings (F3-093, as F3-051), next to the engine's volumes, keys and touch layout in the save store's
 * settings: the graphics level (F3-083) and the share of the window drawn, how the aim finds heights (F3-075) and
 * whether the landing marker shows. A value that cannot be read keeps the default. Choices are kept as numbers, not
 * names, which a shrunk release build may change.
 */
public final class TumbleSettings {

    public static final String GRAPHICS = "game.graphics";
    public static final String RESOLUTION = "game.resolution";
    public static final String AIM = "game.aim";
    public static final String MARKER = "game.landingMarker";
    private static final int[] RESOLUTIONS = {100, 75, 50};
    private static final AimMode[] AIMS = {AimMode.UNDER_POINTER_AND_SNAP, AimMode.UNDER_POINTER, AimMode.LEVEL};

    public GraphicsLevel graphics;
    /** The share of the window the world is drawn at, per cent: 100, 75 or 50. */
    public int resolution;
    public AimMode aim = AimMode.UNDER_POINTER_AND_SNAP;
    public boolean landingMarker = true;

    private TumbleSettings(GraphicsLevel graphics, int resolution) {
        this.graphics = graphics;
        this.resolution = resolution;
    }

    /**
     * Reads the settings.
     *
     * @param device the device's own level, kept until another is chosen
     * @param phone whether the device is a phone, which starts at a resolution of 75%
     */
    public static TumbleSettings read(SaveData store, GraphicsLevel device, boolean phone) {
        TumbleSettings s = new TumbleSettings(device, phone ? 75 : 100);
        GraphicsLevel[] levels = GraphicsLevel.values();
        int level = store.getInt(GRAPHICS, -1);
        s.graphics = level >= 0 && level < levels.length ? levels[level] : device;
        int r = store.getInt(RESOLUTION, s.resolution);
        for (int allowed : RESOLUTIONS) {
            if (r == allowed) {
                s.resolution = r;
            }
        }
        int aim = store.getInt(AIM, 0);
        s.aim = aim >= 0 && aim < AIMS.length ? AIMS[aim] : AIMS[0];
        s.landingMarker = store.getBool(MARKER, true);
        return s;
    }

    public void write(SaveData store) {
        store.set(GRAPHICS, graphics.ordinal());
        store.set(RESOLUTION, resolution);
        store.set(AIM, Arrays.asList(AIMS).indexOf(aim));
        store.set(MARKER, landingMarker);
    }

    /** Sets the level and the share drawn, from the next frame on; areas made later follow the level. */
    public void apply(Renderer renderer) {
        if (renderer.graphicsLevel() != graphics) {
            renderer.setGraphicsLevel(graphics);
        }
        renderer.setRenderScale(resolution / 100f);   // after the level, which sets a scale of its own
    }

    public void nextGraphics() {
        GraphicsLevel[] all = GraphicsLevel.values();
        graphics = all[(graphics.ordinal() + 1) % all.length];
    }

    public void nextResolution() {
        for (int i = 0; i < RESOLUTIONS.length; i++) {
            if (RESOLUTIONS[i] == resolution) {
                resolution = RESOLUTIONS[(i + 1) % RESOLUTIONS.length];
                return;
            }
        }
        resolution = RESOLUTIONS[0];
    }

    public void nextAim() {
        for (int i = 0; i < AIMS.length; i++) {
            if (AIMS[i] == aim) {
                aim = AIMS[(i + 1) % AIMS.length];
                return;
            }
        }
        aim = AIMS[0];
    }

    public String graphicsText() {
        return "Graphics: " + switch (graphics) {
            case LOW -> "low";
            case MEDIUM -> "medium";
            case HIGH -> "high";
        };
    }

    public String resolutionText() {
        return "Resolution: " + resolution + "%";
    }

    public String aimText() {
        return "Aim: " + switch (aim) {
            case UNDER_POINTER_AND_SNAP -> "to targets and ledges";
            case UNDER_POINTER -> "under the pointer";
            case LEVEL -> "level";
        };
    }

    public String markerText() {
        return "Landing marker: " + (landingMarker ? "on" : "off");
    }
}
