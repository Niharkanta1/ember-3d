package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.audio.Audio;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.PointLight;

/** What goes with a shot (F3-163, F3-164): the light of the muzzle for a moment, and the case that falls. */
public final class ShotEffects {

    private static final int CASES = 24;
    private static final float LIGHT_SECONDS = 0.05f;
    private static final float GRAVITY = 9.81f;
    private static final float STAYS = 6f;

    private static final class Case {
        int entity;
        final Vector3 speed = new Vector3();
        float ground;
        float left;
        int bounces;
    }

    private final World world;
    private final Audio audio;
    private final int light;
    private final PointLight lamp;
    private float lightLeft;
    private final Array<Case> cases = new Array<>();
    private int next;

    public ShotEffects(World world, PrefabLibrary prefabs, Audio audio) {
        this.world = world;
        this.audio = audio;
        light = world.create();
        world.add(light, new Transform());
        lamp = world.add(light, new PointLight());
        lamp.color.set(1f, 0.72f, 0.4f, 1f);
        lamp.range = 7f;
        lamp.intensity = 0f;
        for (int i = 0; i < CASES; i++) {
            Case c = new Case();
            c.entity = prefabs.spawn(world, "prefab.case", 0f, -60f, 0f);
            cases.add(c);
        }
    }

    /** The muzzle's light. */
    public void flash(Vector3 muzzle) {
        world.get(light, Transform.class).teleport(muzzle.x, muzzle.y, muzzle.z);
        lightLeft = LIGHT_SECONDS;
        lamp.intensity = 14f;
    }

    /** A case out of the port, to the right of who shoots. */
    public void eject(Vector3 port, Vector3 right, float ground) {
        Case c = cases.get(next);
        next = (next + 1) % CASES;
        world.get(c.entity, Transform.class).teleport(port.x, port.y, port.z);
        c.speed.set(right).scl(MathUtils.random(1.6f, 2.4f)).add(0f, MathUtils.random(1.2f, 2f), 0f);
        c.ground = ground;
        c.left = STAYS;
        c.bounces = 0;
    }

    /** Each frame. */
    public void update(float delta) {
        lightLeft -= delta;
        if (lightLeft <= 0f) {
            lamp.intensity = 0f;
        }
        for (int i = 0; i < CASES; i++) {
            Case c = cases.get(i);
            if (c.left <= 0f) {
                continue;
            }
            c.left -= delta;
            Transform t = world.get(c.entity, Transform.class);
            if (c.left <= 0f) {
                t.teleport(0f, -60f, 0f);
                continue;
            }
            if (c.bounces > 2) {
                continue;
            }
            c.speed.y -= GRAVITY * delta;
            t.position.mulAdd(c.speed, delta);
            t.rotate(Vector3.Y, 900f * delta).rotate(Vector3.X, 500f * delta).rotation.nor();
            if (t.position.y < c.ground + 0.008f) {
                t.position.y = c.ground + 0.008f;
                c.speed.scl(0.45f, -0.35f, 0.45f);
                if (c.bounces++ == 0) {
                    audio.playAt("sfx.case", t.position.x, t.position.y, t.position.z, 0.5f, MathUtils.random(0.9f, 1.1f));
                } else if (c.bounces > 2) {
                    t.setRotation(MathUtils.random(360f), 0f, 0f);
                }
            }
        }
    }
}
