package dev.ember3d.demo.shaders;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import dev.ember3d.render.Model;

/**
 * Instancing and decals (F3-018): {@link #COUNT} glowing bolts, all {@link Model#instanced}, fly in arcs from the sea
 * onto the island; where one in {@link #SCORCH_EVERY} lands it leaves a scorch decal that fades after {@link #SCORCH_SECONDS} and flies again.
 * Key 9 hides them (and stops new scorch marks).
 */
final class Projectiles {

    static final int COUNT = 300;
    static final String MODEL = "model.rock";
    static final String MATERIAL = "material.bolt";
    static final String SCORCH = "texture.scorch";
    static final float SCALE = 0.35f;
    /** One bolt in this many leaves a scorch mark, so the island is not covered. */
    static final int SCORCH_EVERY = 4;
    static final float SCORCH_SECONDS = 8f;
    static final float SCORCH_FADE = 2f;
    /** Half the island's side, less a margin: where bolts land. */
    static final float LAND = 10.5f;
    static final float START_RADIUS = 20f;
    static final float MIN_FLIGHT = 2.5f;
    static final float MAX_FLIGHT = 4.5f;
    static final float ARC_HEIGHT = 6f;

    private final Transform[] transforms = new Transform[COUNT];
    private final Model[] models = new Model[COUNT];
    /** Per bolt: start x, z, landing x, z, flight seconds, seconds flown. */
    private final float[] flights = new float[COUNT * 6];
    private final DecalStyle scorch = new DecalStyle(SCORCH).setSize(1.1f).setLifetime(SCORCH_SECONDS, SCORCH_FADE);
    private boolean visible = true;

    void enter(World world) {
        for (int i = 0; i < COUNT; i++) {
            int bolt = world.create();
            transforms[i] = new Transform();
            transforms[i].scale.set(SCALE, SCALE, SCALE);
            world.add(bolt, transforms[i]);
            Model model = new Model(MODEL);
            model.material = MATERIAL;
            model.instanced = true;
            world.add(bolt, model);
            models[i] = model;
            launch(i);
            flights[i * 6 + 5] = MathUtils.random(flights[i * 6 + 4]);   // spread out at the start
        }
    }

    void update(float delta, Decals decals, boolean toggle) {
        if (toggle) {
            visible = !visible;
            for (Model m : models) {
                m.visible = visible;
            }
        }
        for (int i = 0; i < COUNT; i++) {
            int f = i * 6;
            flights[f + 5] += delta;
            float t = flights[f + 5] / flights[f + 4];
            if (t >= 1f) {
                if (visible && i % SCORCH_EVERY == 0) {
                    decals.spawn(scorch, flights[f + 2], 0f, flights[f + 3], 0f, 1f, 0f, MathUtils.random(360f));
                }
                launch(i);
                t = 0f;
            }
            float x = MathUtils.lerp(flights[f], flights[f + 2], t);
            float z = MathUtils.lerp(flights[f + 1], flights[f + 3], t);
            float y = 4f * ARC_HEIGHT * t * (1f - t) + SCALE * (1f - t);
            transforms[i].position.set(x, y, z);
        }
    }

    private void launch(int i) {
        int f = i * 6;
        float a = MathUtils.random(MathUtils.PI2);
        flights[f] = MathUtils.cos(a) * START_RADIUS;
        flights[f + 1] = MathUtils.sin(a) * START_RADIUS;
        flights[f + 2] = MathUtils.random(-LAND, LAND);
        flights[f + 3] = MathUtils.random(-LAND, LAND);
        flights[f + 4] = MathUtils.random(MIN_FLIGHT, MAX_FLIGHT);
        flights[f + 5] = 0f;
    }
}
