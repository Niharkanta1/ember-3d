package dev.ember3d.kit.selection;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import java.util.Objects;

/**
 * Draws health bars over the selected and the hurt, and the frame while it is drawn (F3-145), with one white picture in
 * one draw call. Give it the size of the whole stage and put it below the other widgets.
 */
@PublicApi
public final class SelectionOverlay extends Actor {

    /** Bars over all who are hurt, not only the selected. */
    public boolean hurt = true;
    /** Width and height of a bar, in units of the stage. */
    public float barWidth = 26f;
    public float barHeight = 3f;
    public final Color frame = new Color(0.4f, 1f, 0.45f, 1f);

    private final World world;
    private final Selection selection;
    private final SelectionControls controls;
    private final Camera camera;
    private final Time time;
    private final Drawable white;
    private final dev.ember3d.ecs.Family family;
    private final Vector3 at = new Vector3();

    /** @param controls whose frame is drawn; null for none */
    public SelectionOverlay(World world, Selection selection, SelectionControls controls, Camera camera, Time time,
            Drawable white) {
        this.world = Objects.requireNonNull(world, "world");
        this.selection = Objects.requireNonNull(selection, "selection");
        this.controls = controls;
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.white = Objects.requireNonNull(white, "white");
        family = world.family(Selectable.class, Health.class, Transform.class);
        setTouchable(Touchable.disabled);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        IntArray chosen = selection.units();
        if (hurt) {
            IntArray all = family.entities();
            for (int i = 0; i < all.size; i++) {
                int e = all.get(i);
                Health h = world.get(e, Health.class);
                if (h.current >= 0 && h.current < h.max && !world.get(e, Selectable.class).hidden
                        && !chosen.contains(e)) {
                    bar(batch, e, h, parentAlpha);
                }
            }
        }
        for (int i = 0; i < chosen.size; i++) {
            Health h = world.get(chosen.get(i), Health.class);
            if (h != null) {
                bar(batch, chosen.get(i), h, parentAlpha);
            }
        }
        Rectangle r = controls == null ? null : controls.frame();
        if (r != null) {
            float x = getX() + r.x * getWidth();
            float y = getY() + (1f - r.y - r.height) * getHeight();
            float w = r.width * getWidth();
            float h = r.height * getHeight();
            batch.setColor(frame.r, frame.g, frame.b, 0.15f * parentAlpha);
            white.draw(batch, x, y, w, h);
            batch.setColor(frame.r, frame.g, frame.b, parentAlpha);
            white.draw(batch, x, y, w, 1f);
            white.draw(batch, x, y + h - 1f, w, 1f);
            white.draw(batch, x, y, 1f, h);
            white.draw(batch, x + w - 1f, y, 1f, h);
        }
        batch.setColor(Color.WHITE);
    }

    private void bar(Batch batch, int e, Health health, float alpha) {
        if (health.dead || health.max <= 0) {
            return;
        }
        Selectable s = world.get(e, Selectable.class);
        world.transforms().getInterpolatedWorldPosition(e, time.alpha(), at);
        at.y += s.height + 0.3f;
        float ahead = (at.x - camera.position.x) * camera.direction.x + (at.y - camera.position.y) * camera.direction.y
                + (at.z - camera.position.z) * camera.direction.z;
        if (ahead < camera.near) {
            return;
        }
        at.prj(camera.combined);
        float w = barWidth * (s.priority <= 0 ? 2f : 1f);
        float x = getX() + (at.x + 1f) / 2f * getWidth() - w / 2f;
        float y = getY() + (at.y + 1f) / 2f * getHeight();
        if (x > getX() + getWidth() || x + w < getX() || y > getY() + getHeight() || y < getY()) {
            return;
        }
        float share = health.current < 0 ? 1f : Math.min(1f, health.current / (float) health.max);
        batch.setColor(0f, 0f, 0f, 0.6f * alpha);
        white.draw(batch, x - 1f, y - 1f, w + 2f, barHeight + 2f);
        batch.setColor(share > 0.5f ? 0.3f : 1f, share > 0.25f ? 0.85f : 0.25f, 0.2f, alpha);
        white.draw(batch, x, y, w * share, barHeight);
    }
}
