package dev.ember3d.demo.shaders;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.input.Input;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.PostEffects;

/**
 * The demo's post effects (F3-014): every built-in effect plus the demo's own {@code shader.scanlines}, in one chain.
 * Until the player presses something, presets change every {@link #PRESET_SECONDS} seconds. Keys 1-7 and 0 switch single
 * effects; space or a tap moves to the next preset (and stops the automatic change).
 */
final class PostShowcase {

    static final float PRESET_SECONDS = 6f;
    /** The pixelate effect's pixel size, also the cameras' pixel snap while it is on (F3-019). */
    static final float PIXEL_SIZE = 5f;
    /** Effect names in their toggle keys' order (1-7, 0); the chain runs edges first, see {@link #CHAIN}. */
    static final String[] SHADERS = {"ember.glow", "ember.pixelate", "ember.grade", "ember.vignette", "ember.fade",
        "shader.scanlines", "ember.edges", "ember.fxaa"};
    static final String[] TOGGLES = {"toggle_glow", "toggle_pixelate", "toggle_grade", "toggle_vignette",
        "toggle_fade", "toggle_scanlines", "toggle_edges", "toggle_fxaa"};
    /** Each effect's name in the caption, in {@link #SHADERS} order. */
    static final String[] LABELS = {"glow", "pixelate", "grade", "vignette", "fade", "CRT scanlines", "edges", "smooth edges"};
    /** The chain order, as indexes into {@link #SHADERS}: edges on the plain scene, smoothed, then the rest. */
    static final int[] CHAIN = {6, 7, 0, 1, 2, 3, 4, 5};
    /**
     * Which effects each preset enables, in {@link #SHADERS} order. The demo's CRT scanlines are in no preset: key 6
     * turns them on.
     */
    static final boolean[][] PRESETS = {
        {true, false, true, true, false, false, false, false},    // the default look: glow, grading, vignette
        {false, true, false, true, false, false, false, false},   // pixelated with fewer colours
        {false, false, false, false, false, false, false, false}, // no effects: the world draws straight to the window
        {true, false, true, true, true, false, false, false},     // fading to black and back
        {true, false, true, false, false, false, true, false},    // screen-space edges (F3-015) with glow and grading
    };

    private final PostEffect[] effects = new PostEffect[SHADERS.length];
    private int preset;
    private float presetTime;
    private final boolean[] on = new boolean[SHADERS.length];
    private String caption = "";
    private boolean captionChanged;
    private boolean automatic = true;
    private float time;

    void enter(PostEffects post) {
        post.clear();
        for (int i : CHAIN) {
            effects[i] = post.add(SHADERS[i]);
        }
        effects[0].set("threshold", 0.9f).set("intensity", 1.1f);
        effects[1].set("pixelSize", PIXEL_SIZE).set("colorLevels", 6f);
        effects[2].set("saturation", 1.2f).set("contrast", 1.08f).set("tint", 1f, 0.97f, 0.92f, 1f);
        effects[3].set("strength", 0.45f);
        effects[6].set("color", 0.1f, 0.06f, 0.12f, 0.85f);
        apply(0);
    }

    void update(float delta, Input input) {
        time += delta;
        for (int i = 0; i < TOGGLES.length; i++) {
            if (input.justPressed(TOGGLES[i])) {
                effects[i].enabled = !effects[i].enabled;
                automatic = false;
                refreshCaption(-1);
            }
        }
        if (input.justPressed("next_preset")) {
            automatic = false;
            apply((preset + 1) % PRESETS.length);
        } else if (automatic) {
            presetTime += delta;
            if (presetTime >= PRESET_SECONDS) {
                apply((preset + 1) % PRESETS.length);
            }
        }
        // 0 -> black -> 0 every three seconds while the fade is on
        effects[4].set("amount", 0.5f - 0.5f * MathUtils.cos(time * MathUtils.PI2 / 3f));
    }

    /** The caption for the current state (F3-017); built only when the preset or a toggle changes. */
    String caption() {
        return caption;
    }

    /** True once after the caption changed; the scene then sets its label's text. */
    boolean captionChanged() {
        boolean changed = captionChanged;
        captionChanged = false;
        return changed;
    }

    /**
     * The caption for a preset ({@code preset} 0 or more) or for effects switched with keys ({@code preset} -1):
     * the effects that are on, in {@link #SHADERS} order, and how to move on.
     */
    static String caption(int preset, boolean[] enabled) {
        StringBuilder b = new StringBuilder(96);
        b.append(preset >= 0 ? "Preset " + (preset + 1) + "/" + PRESETS.length + ": " : "Keys: ");
        int count = 0;
        for (int i = 0; i < enabled.length; i++) {
            if (enabled[i]) {
                b.append(count++ == 0 ? "" : ", ").append(LABELS[i]);
            }
        }
        if (count == 0) {
            b.append("no post effects");
        }
        return b.append(" - tap or space for the next preset").toString();
    }

    private void refreshCaption(int shownPreset) {
        for (int i = 0; i < effects.length; i++) {
            on[i] = effects[i].enabled;
        }
        caption = caption(shownPreset, on);
        captionChanged = true;
    }

    /** Window pixels per snapped camera pixel: the pixel size while pixelate is on, else 0 (F3-019). */
    float pixelSnap() {
        return effects[1] != null && effects[1].enabled ? PIXEL_SIZE : 0f;
    }

    /** The preset shown (tests). */
    int preset() {
        return preset;
    }

    private void apply(int index) {
        preset = index;
        presetTime = 0f;
        for (int i = 0; i < effects.length; i++) {
            effects[i].enabled = PRESETS[index][i];
        }
        refreshCaption(index);
    }
}
