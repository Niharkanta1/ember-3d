package dev.ember3d.demo.strategy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Selectable;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.FogOfWar;
import dev.ember3d.kit.strategy.ResourceNode;

/** The whole map in a corner: the land under its fog, everybody one sees, and what the camera looks at. */
final class SmallMap extends Actor implements Disposable {

    private static final float EVERY = 0.4f;
    private static final Color GOLD = new Color(1f, 0.85f, 0.25f, 1f);
    private static final Color WOOD = new Color(0.12f, 0.32f, 0.12f, 1f);
    private static final Color ALARM = new Color(1f, 0.2f, 0.15f, 1f);

    /** Told a place on the ground that was tapped; right with the right button. */
    interface Tapped {
        void at(float x, float z, boolean right);
    }

    private final Field field;
    private final FogOfWar eyes;
    private final Show show;
    private final PerspectiveCamera camera;
    private final Drawable white;
    private final Family things;
    private final int size;
    private final int[] land;
    private final Pixmap pixels;
    private final Texture picture;
    private final Vector3 at = new Vector3();
    private final Vector3 before = new Vector3();
    private final Ray ray = new Ray();
    private float wait;
    private float alarmX;
    private float alarmZ;
    private float alarm;

    SmallMap(Field field, FogOfWar eyes, Show show, PerspectiveCamera camera, Drawable white, Tapped tapped) {
        this.field = field;
        this.eyes = eyes;
        this.show = show;
        this.camera = camera;
        this.white = white;
        things = field.world.family(Selectable.class, Transform.class);
        size = field.grid.width();
        land = new int[size * size];
        Color c = new Color();
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                float px = field.grid.centerX(x);
                float pz = field.grid.centerZ(z);
                float h = field.ground.heightAt(px, pz);
                boolean wet = field.ground.waterAt(px, pz) > h;
                boolean open = field.grid.isWalkable(x, z);
                if (wet) {
                    c.set(0.20f, 0.42f, 0.60f, 1f).lerp(0.55f, 0.68f, 0.62f, 1f, open ? 0.6f : 0f);
                } else {
                    c.set(0.40f, 0.55f, 0.28f, 1f).lerp(0.80f, 0.78f, 0.60f, 1f, Math.max(0f, Math.min(1f, h / 14f)));
                    if (!open) {
                        c.set(0.45f, 0.42f, 0.38f, 1f);
                    }
                }
                land[z * size + x] = Color.rgba8888(c);
            }
        }
        pixels = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixels.setBlending(Pixmap.Blending.None);
        picture = new Texture(pixels);
        setName("map");
        addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                tapped.at(field.half - x / getWidth() * 2f * field.half, y / getHeight() * 2f * field.half - field.half,
                        button == 1);
                return button == 0;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer) {
                touchDown(event, x, y, pointer, 0);
            }
        });
    }

    /** Something happens there. */
    void alarm(float x, float z) {
        alarmX = x;
        alarmZ = z;
        alarm = 4f;
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        alarm -= delta;
        wait -= delta;
        if (wait > 0f) {
            return;
        }
        wait = EVERY;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                float px = field.grid.centerX(x);
                float pz = field.grid.centerZ(z);
                int c = land[z * size + x];
                if (!eyes.sees(px, pz)) {
                    c = eyes.explored(px, pz) ? c >>> 1 & 0x7f7f7f00 | 0xff : 0x10141cff;
                }
                pixels.drawPixel(size - 1 - x, size - 1 - z, c);   // +Z is up and +X is left, as the camera begins
            }
        }
        picture.draw(pixels, 0, 0);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        batch.setColor(0f, 0f, 0f, 0.8f * parentAlpha);
        white.draw(batch, getX() - 2f, getY() - 2f, getWidth() + 4f, getHeight() + 4f);
        batch.setColor(1f, 1f, 1f, parentAlpha);
        batch.draw(picture, getX(), getY(), getWidth(), getHeight());
        IntArray all = things.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (!eyes.knows(e)) {
                continue;
            }
            Vector3 p = field.world.get(e, Transform.class).position;
            ResourceNode node = field.world.get(e, ResourceNode.class);
            Team team = field.world.get(e, Team.class);
            if (node != null) {
                boolean gold = node.kind.equals("gold");
                dot(batch, p.x, p.z, gold ? 4f : 2f, gold ? GOLD : WOOD, parentAlpha);
            } else {
                boolean big = field.world.has(e, Building.class);
                dot(batch, p.x, p.z, big ? 5f : 3f, show.colour(team == null ? 0 : team.id), parentAlpha);
            }
        }
        if (alarm > 0f && alarm % 0.5f > 0.2f) {
            dot(batch, alarmX, alarmZ, 11f, ALARM, 0.7f * parentAlpha);
        }
        view(batch, parentAlpha);
        batch.setColor(Color.WHITE);
    }

    private void dot(Batch batch, float x, float z, float wide, Color c, float alpha) {
        batch.setColor(c.r, c.g, c.b, alpha);
        white.draw(batch, mapX(x) - wide / 2f, mapY(z) - wide / 2f, wide, wide);
    }

    private float mapX(float x) {
        return getX() + (field.half - x) / (2f * field.half) * getWidth();
    }

    private float mapY(float z) {
        return getY() + (z + field.half) / (2f * field.half) * getHeight();
    }

    /** What the camera looks at, as a line of dots round it. */
    private void view(Batch batch, float alpha) {
        batch.setColor(1f, 1f, 1f, 0.9f * alpha);
        for (int i = 0; i <= 4; i++) {
            float sx = i == 1 || i == 2 ? 1f : -1f;
            float sy = i == 2 || i == 3 ? 1f : -1f;
            ray.origin.set(camera.position);
            at.set(sx, sy * 0.999f, 0.5f).prj(camera.invProjectionView);
            ray.direction.set(at).sub(camera.position).nor();
            float far = ray.direction.y > -0.05f ? 200f : -(camera.position.y - 1f) / ray.direction.y;
            at.set(ray.origin).mulAdd(ray.direction, Math.min(200f, far));
            at.x = Math.max(-field.half, Math.min(field.half, at.x));
            at.z = Math.max(-field.half, Math.min(field.half, at.z));
            for (int k = 0; i > 0 && k < 24; k++) {
                float x = before.x + (at.x - before.x) * k / 24f;
                float z = before.z + (at.z - before.z) * k / 24f;
                white.draw(batch, mapX(x) - 0.6f, mapY(z) - 0.6f, 1.2f, 1.2f);
            }
            before.set(at);
        }
    }

    @Override
    public void dispose() {
        picture.dispose();
        pixels.dispose();
    }
}
