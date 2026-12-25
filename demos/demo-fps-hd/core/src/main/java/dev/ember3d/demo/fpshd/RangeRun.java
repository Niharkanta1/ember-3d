package dev.ember3d.demo.fpshd;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.Recoiled;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Intent;
import java.util.Locale;

/** Aims every weapon at every target of the range, from 5 to 200 m, for a run without a person (F3-165). */
final class RangeRun {

    private static final float EACH = 1.8f;
    /** So long the sight is on a target before the shot. */
    private static final float HOLDS = 0.7f;
    private static final float LOADS = 5f;
    private static final Vector3 PLACE = new Vector3(5f, 0.05f, 5f);

    private final LevelPlay play;
    private final PlayerView view;
    private final IntArray targets = new IntArray();
    private final Vector3 to = new Vector3();
    private final int[] hits;
    private float left = EACH;
    private int target;
    private int gun;
    private int farthest;
    private boolean fired;

    RangeRun(LevelPlay play, PlayerView view) {
        this.play = play;
        this.view = view;
        hits = new int[play.guns.length];
        for (int i = 5; i <= 200; i++) {   // near ones first
            int e = play.world.findByName("target-" + i);
            if (e != World.NONE) {
                targets.add(e);
            }
        }
        play.world.get(play.player, Transform.class).teleport(PLACE);
        play.world.add(play.player, new Intent());
        play.eventsOn(Damaged.class, d -> {
            if (targets.contains(d.target()) && !done()) {
                hits[gun]++;
                farthest = Math.max(farthest, Math.round(play.at(d.target()).z - PLACE.z));
            }
        });
        play.eventsOn(Recoiled.class, r -> fired |= r.entity() == play.player);
        view.want(0);
    }

    boolean done() {
        return gun == play.guns.length;
    }

    /** Whether the picture goes through the glass of a scope now. */
    boolean scoped() {
        return !done() && gun == Loadout.MARKSMAN && view.held().view.aimed > 0.99f;
    }

    String told() {
        return String.format(Locale.ROOT, "%d targets; hits: pistol %d, rifle %d, marksman's %d; the farthest at %d m",
                targets.size, hits[0], hits[1], hits[2], farthest);
    }

    void update(float delta) {
        if (done()) {
            return;
        }
        left -= delta;
        view.scriptAims = play.gun == gun;
        to.set(play.at(targets.get(target))).add(0f, 1.1f, 0f).sub(view.camera.eye);
        float flat = (float) Math.hypot(to.x, to.z);
        float part = 1f - (float) Math.exp(-18f * delta);
        view.camera.yaw += (MathUtils.atan2(to.x, to.z) * MathUtils.radiansToDegrees - view.camera.yaw) * part;
        view.camera.pitch += (MathUtils.atan2(to.y, flat) * MathUtils.radiansToDegrees - view.camera.pitch) * part;
        if (left < EACH - HOLDS && play.gun == gun && view.held().view.aimed > 0.99f) {
            view.fire();
        }
        if (left <= 0f && (fired || left < -LOADS)) {   // it may have to load first
            left = EACH;
            fired = false;
            if (++target == targets.size) {
                target = 0;
                if (++gun < play.guns.length) {
                    view.want(gun);
                    left = EACH + 1f;
                }
            }
        }
    }
}
