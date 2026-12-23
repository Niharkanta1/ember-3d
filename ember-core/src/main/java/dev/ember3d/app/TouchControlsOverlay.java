package dev.ember3d.app;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.glutils.HdpiUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.input.TouchControlsConfig;
import dev.ember3d.input.internal.TouchControls;
import dev.ember3d.ui.UiSkins;

/**
 * Draws the on-screen controls (F-022, I-122, I-225) over the finished frame, in window coordinates, with skin
 * drawables: the generated pixel look by default, or a game's own drawables from the skin asset named by
 * {@code EngineConfig.touchControlsSkin} (any of {@code touch-base}, {@code touch-knob}, {@code touch-button},
 * {@code touch-button-down}, {@code touch-dpad}, {@code touch-dpad-down}). Held parts are drawn brighter; controls
 * that are not live (another input context on top) are not drawn. Labels are white with a dark edge, to be read on any
 * ground, and smaller where their button is too narrow. Created on first use.
 */
final class TouchControlsOverlay implements Disposable {

    /** How much of a button's width its label may take. */
    private static final float LABEL_WIDTH = 0.82f;

    private final Skin defaults = UiSkins.touch();
    private final Skin custom;
    private final BitmapFont font = new BitmapFont();
    private final GlyphLayout layout = new GlyphLayout();
    private final Matrix4 projection = new Matrix4();

    TouchControlsOverlay(Skin custom) {
        this.custom = custom;
        font.getRegion().getTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
        font.setUseIntegerPositions(false);
    }

    private Drawable drawable(String name) {
        if (custom != null && custom.has(name, Drawable.class)) {
            return custom.getDrawable(name);
        }
        return defaults.getDrawable(name);
    }

    void draw(TouchControls controls, Batch batch, float width, float height) {
        TouchControlsConfig config = controls.config();
        float alpha = controls.opacity();
        // The controls are laid out on the whole screen (their touch areas are), so draw them there and not in the
        // game's letterboxed viewport, which the frame leaves set (a 160x144 game on a 16:9 phone has wide bars).
        HdpiUtils.glViewport(0, 0, (int) width, (int) height);
        projection.setToOrtho2D(0f, 0f, width, height);
        batch.setProjectionMatrix(projection);
        batch.begin();
        if (controls.stickShown()) {
            float r = controls.stickRadius();
            boolean held = controls.stickHeld();
            if (controls.isDpad()) {
                batch.setColor(1f, 1f, 1f, Math.min(1f, alpha * (held ? 2f : 1.2f)));
                draw(batch, drawable(held ? "touch-dpad-down" : "touch-dpad"), controls.baseX(), controls.baseY(), r);
            } else {
                batch.setColor(1f, 1f, 1f, Math.min(1f, alpha * (held ? 1.6f : 1f)));
                draw(batch, drawable("touch-base"), controls.baseX(), controls.baseY(), r);
                batch.setColor(1f, 1f, 1f, Math.min(1f, alpha * (held ? 2.2f : 1.4f)));
                draw(batch, drawable("touch-knob"), controls.knobX(), controls.knobY(), r * 0.45f);
            }
        }
        if (controls.aimShown()) {   // the twin-stick aim stick (I-320): faint while idle
            float r = controls.aimRadius();
            boolean held = controls.aimHeld();
            batch.setColor(1f, 1f, 1f, Math.min(1f, alpha * (held ? 1.6f : 0.6f)));
            draw(batch, drawable("touch-base"), controls.aimBaseX(), controls.aimBaseY(), r);
            batch.setColor(1f, 1f, 1f, Math.min(1f, alpha * (held ? 2.2f : 0.8f)));
            draw(batch, drawable("touch-knob"), controls.aimKnobX(), controls.aimKnobY(), r * 0.45f);
        }
        for (int i = 0; i < controls.buttonCount(); i++) {
            if (!controls.buttonShown(i)) {
                continue;
            }
            boolean down = controls.pressed(i);
            float x = controls.buttonX(i);
            float y = controls.buttonY(i);
            batch.setColor(1f, 1f, 1f, Math.min(1f, alpha * (down ? 2.2f : 1.2f)));
            draw(batch, drawable(down ? "touch-button-down" : "touch-button"), x, y, controls.buttonRadius(i));
            String label = config.buttons().get(i).label();
            if (!label.isEmpty()) {
                label(batch, label, x, y, controls.buttonRadius(i), Math.max(1f, controls.density() * 1.5f),
                        Math.min(1f, alpha * 2.5f));
            }
        }
        batch.end();
        batch.setColor(Color.WHITE);
    }

    private void label(Batch batch, String text, float x, float y, float radius, float scale, float alpha) {
        font.getData().setScale(scale);
        font.setColor(0.05f, 0.05f, 0.1f, alpha * 0.6f);
        layout.setText(font, text);
        float room = radius * 2f * LABEL_WIDTH;
        if (layout.width > room) {
            font.getData().setScale(scale * room / layout.width);
            layout.setText(font, text);
        }
        float left = x - layout.width / 2f;
        float top = y + layout.height / 2f;
        float edge = Math.max(1f, font.getData().scaleX * 0.7f);
        for (int i = 0; i < 4; i++) {
            font.draw(batch, layout, left + (i < 2 ? -edge : edge), top + (i % 2 == 0 ? -edge : edge));
        }
        font.setColor(1f, 1f, 1f, alpha);
        layout.setText(font, text);
        font.draw(batch, layout, left, top);
    }

    private static void draw(Batch batch, Drawable drawable, float x, float y, float radius) {
        drawable.draw(batch, x - radius, y - radius, radius * 2f, radius * 2f);
    }

    @Override
    public void dispose() {
        defaults.dispose();
        font.dispose();
    }
}
