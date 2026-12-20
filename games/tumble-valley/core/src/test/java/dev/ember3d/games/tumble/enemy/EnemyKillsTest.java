package dev.ember3d.games.tumble.enemy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Ragdoll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Each enemy can be killed by the gun, by an exploding barrel and, the light ones, by being knocked off a ledge
 * (F3-092 criterion 1), headless with physics in the safe place of the valley of seed 7. Each fight is played until
 * the enemy dies or 20 seconds pass.
 */
class EnemyKillsTest {

    private static final float MOST_SECONDS = 20f;

    private HeadlessFight f;
    private final IntArray died = new IntArray();
    private final IntArray hurtByNothing = new IntArray();

    private void begin() throws Exception {
        f = new HeadlessFight(7L);
        f.h.events.on(Died.class, d -> died.add(d.entity()));
        f.h.events.on(Damaged.class, d -> {
            if (d.source() == World.NONE) {
                hurtByNothing.add(d.target());
            }
        });
        f.putPlayer(f.start(16f, 0f, 16f));
    }

    @AfterEach
    void close() {
        if (f != null) {
            f.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"scuttler", "lobber", "bruiser"})
    void eachKindDiesToTheGun(String kind) throws Exception {
        begin();
        int e = f.spawn(kind, f.start(23f, 0f, 16f));
        int frames = 0;
        for (; frames < MOST_SECONDS * 60 && !died.contains(e); frames++) {
            if ("bruiser".equals(kind)) {
                turnAway(e);   // its armour is in front: it is shot in the back, as while it rests after a charge
            }
            f.fireAt(e, middle(e));
            f.step();
        }
        System.out.println(kind + " by the gun: dead after " + frames + " frames");
        assertThat(died.contains(e)).as(kind + " died").isTrue();
        assertThat(f.h.world.has(e, Ragdoll.class)).as("as a ragdoll").isTrue();
    }

    @Test
    void theBruisersArmourStopsShotsFromTheFront() throws Exception {
        begin();
        int e = f.spawn("bruiser", f.start(24f, 0f, 16f));
        hold(e);
        for (int i = 0; i < 180; i++) {
            face(e, f.position(f.player).x - f.position(e).x, f.position(f.player).z - f.position(e).z);
            f.fireAt(e, middle(e));
            f.step();
        }
        assertThat(f.health(e).current).as("health after three seconds of shots in its face")
                .isEqualTo(f.health(e).max);
    }

    @ParameterizedTest
    @ValueSource(strings = {"scuttler", "lobber", "bruiser"})
    void eachKindDiesToAnExplodingBarrel(String kind) throws Exception {
        begin();
        Vector3 at = f.start(23f, 0f, 16f);
        int e = f.spawn(kind, at);
        hold(e);
        f.step();
        Vector3 p = f.position(e);
        // a barrel beside it, and for the Bruiser a second one that the first sets off: the first blast stuns it, so
        // the second hurts it twice over
        int first = f.h.prefabs.spawn(f.h.world, "prefab.barrel", p.x + 1.2f, p.y, p.z + 0.6f);
        if ("bruiser".equals(kind)) {
            f.h.prefabs.spawn(f.h.world, "prefab.barrel", p.x + 1.2f, p.y, p.z - 0.9f);
        }
        f.seconds(0.2f);
        f.combat.health().kill(first, World.NONE);
        int frames = 0;
        for (; frames < 4 * 60 && !died.contains(e); frames++) {
            f.step();
        }
        System.out.println(kind + " by a barrel: dead after " + frames + " frames");
        assertThat(died.contains(e)).as(kind + " died").isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"scuttler", "lobber"})
    void theLightKindsDieKnockedOffALedge(String kind) throws Exception {
        begin();
        Vector3 foot = f.start(8f, 0f, 12f);
        f.block(foot, 3f, 4f, 3f);
        f.step();
        int e = f.spawn(kind, new Vector3(foot.x + 1f, foot.y + 4f, foot.z));
        hold(e);
        f.seconds(0.3f);
        assertThat(f.position(e).y).as("on the ledge").isGreaterThan(foot.y + 3.5f);
        // a hit that throws it 3 m away from the ledge's middle, as a blast or a heavy shot does
        f.combat.health().damage(e, 1, f.player, 3f, 0f, 0f);
        int frames = 0;
        for (; frames < 4 * 60 && !died.contains(e); frames++) {
            f.step();
        }
        System.out.println(kind + " knocked off: dead after " + frames + " frames, at y "
                + (f.position(e).y - foot.y));
        assertThat(died.contains(e)).as(kind + " died").isTrue();
        assertThat(hurtByNothing.contains(e)).as("by its landing").isTrue();
    }

    /** Keeps an enemy standing where it is: a Bruiser resting (not stunned: that opens its armour), others stunned. */
    private void hold(int e) {
        Enemy en = f.h.world.get(e, Enemy.class);
        f.h.world.get(e, Swarm.class).active = false;   // as after a charge
        if ("bruiser".equals(en.kind)) {
            f.h.world.get(e, Brain.class).change(BruiserCharge.REST);
            en.cooldown = 1000f;
        } else {
            f.h.world.get(e, Brain.class).change(EnemyBrains.STUNNED);
            en.stunLeft = 1000f;
            en.afterStun = EnemyBrains.IDLE;
        }
    }

    /** Holds a Bruiser and turns its back to the player. */
    private void turnAway(int e) {
        Brain b = f.h.world.get(e, Brain.class);
        if (!BruiserCharge.REST.equals(b.state)) {
            hold(e);
        }
        face(e, f.position(e).x - f.position(f.player).x, f.position(e).z - f.position(f.player).z);
    }

    /** Turns an enemy to face (x, z) at once; it keeps that way while it does not move. */
    private void face(int e, float x, float z) {
        f.h.world.get(e, Transform.class).setRotation(MathUtils.atan2(x, z) * MathUtils.radiansToDegrees, 0f, 0f);
    }

    private float middle(int e) {
        CapsuleBody c = f.h.world.get(e, CapsuleBody.class);
        Transform t = f.h.world.get(e, Transform.class);
        return c == null ? 0.8f : c.height * t.scale.y * 0.5f;
    }
}
