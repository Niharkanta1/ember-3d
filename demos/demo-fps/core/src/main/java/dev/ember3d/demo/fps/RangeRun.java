package dev.ember3d.demo.fps;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Damaged;
import java.util.Locale;

/** Shoots every weapon at every target of the range, for a run without a person. */
final class RangeRun {

    private static final float EACH = 1.6f;

    private final LevelPlay play;
    private final Eyes eyes;
    private final IntArray targets = new IntArray();
    private final Vector3 eye = new Vector3();
    private final Vector3 to = new Vector3();
    private final Vector3 here = new Vector3(4.2f, 0.05f, 4.5f);
    private float left = EACH;
    private int target;
    private int gun;
    private int hits;
    private int damage;

    RangeRun(LevelPlay play, Eyes eyes) {
        this.play = play;
        this.eyes = eyes;
        IntArray all = play.level.entities();
        for (int i = 0; i < all.size; i++) {
            String name = play.world.name(all.get(i));
            if (name != null && name.startsWith("target-")) {
                targets.add(all.get(i));
            }
        }
        play.world.get(play.player, dev.ember3d.ecs.Transform.class).teleport(here);
        play.take(0);
        play.world.add(play.player, new dev.ember3d.kit.common.Intent());
        play.eventsOn(Damaged.class, d -> {
            if (targets.contains(d.target())) {
                hits++;
                damage += d.amount();
            }
        });
    }

    boolean done() {
        return gun == play.guns.length;
    }

    String told() {
        return String.format(Locale.ROOT, "%d hits, %d damage", hits, damage);
    }

    void update(float delta) {
        if (done() || targets.isEmpty()) {
            gun = play.guns.length;
            return;
        }
        left -= delta;
        if (left <= 0f) {
            left = EACH;
            if (++target == targets.size) {
                target = 0;
                if (++gun < play.guns.length) {
                    eyes.want(gun);
                }
                return;
            }
        }
        if (targets.get(target) == World.NONE) {
            return;
        }
        eye.set(play.at(play.player)).add(0f, 1.55f, 0f);
        to.set(play.at(targets.get(target))).add(0f, 1.1f, 0f);
        float flat = (float) Math.hypot(to.x - eye.x, to.z - eye.z);
        eyes.camera.yaw = MathUtils.atan2(to.x - eye.x, to.z - eye.z) * MathUtils.radiansToDegrees;
        eyes.camera.pitch = MathUtils.atan2(to.y - eye.y, flat) * MathUtils.radiansToDegrees;
        if (left < EACH - 0.3f && play.gun == gun) {
            play.weapons.fireAt(play.player, eye.add((to.x - eye.x) / flat * 0.4f, -0.05f, 0f), to);
        }
    }
}
