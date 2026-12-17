package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.assets.internal.ClipSet;
import org.junit.jupiter.api.Test;

/** A second clip on part of the body (F3-068, criteria 1 and 2). */
class LayerTest {

    private static final String RUN = "Running_A";
    private static final String SHOOT = "1H_Ranged_Shoot";
    private static final String MASKS = "\"masks\": { \"upper\": { \"from\": [\"spine\"] } }";

    private final Stage s = new Stage(MASKS, RUN);

    @Test
    void theUpperBodyPlaysTheLayerAndTheLegsRunOnAsWithoutIt() {
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("upper"));
        upper.clip = SHOOT;
        upper.loop = true;
        upper.fadeIn = 0f;
        float time = 0f;
        for (int i = 0; i < 7; i++) {
            s.frame(0.03f);
            time += 0.03f;
        }
        assertSame(s.shown, s.pose(RUN, time), false);
        assertSame(s.shown, s.pose(SHOOT, time), true);
    }

    /** The local transforms of the spine and all below it, or of all others, are the same in both. */
    private void assertSame(ModelInstance a, ModelInstance b, boolean upper) {
        Array<Node> nodes = ClipSet.nodesOf(a.nodes);
        Array<Node> others = ClipSet.nodesOf(b.nodes);
        float[] mask = new ClipFile(s.set).mask("spine");
        int checked = 0;
        for (int i = 0; i < nodes.size; i++) {
            if (mask[i] > 0f == upper) {
                for (int k = 0; k < 16; k++) {
                    assertThat(nodes.get(i).localTransform.val[k]).as(nodes.get(i).id)
                            .isCloseTo(others.get(i).localTransform.val[k], org.assertj.core.api.Assertions.within(1e-4f));
                }
                checked++;
            }
        }
        assertThat(checked).isGreaterThan(5);
    }

    @Test
    void fadingInAndOutMovesNoBoneByJumps() {
        s.animator.clip = "Idle";
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("upper"));
        for (int i = 0; i < 5; i++) {
            s.frame(0.01f);
        }
        upper.play("1H_Melee_Attack_Chop");
        Vector3[] before = Dummy.positions(s.shown);
        float longest = 0f;
        for (int i = 0; i < 160; i++) {
            if (i == 40) {
                upper.play("1H_Melee_Attack_Chop");   // in the middle: from the start again, with a fade
            }
            s.frame(0.01f);
            Vector3[] now = Dummy.positions(s.shown);
            longest = Math.max(longest, Dummy.furthest(before, now));
            before = now;
        }
        // the hand itself comes down at about 8 m/s; a jump would be the 0.5 to 1 m between the poses
        assertThat(longest).isLessThan(0.15f);
        assertThat(upper.finished).isTrue();
        Vector3[] idle = Dummy.positions(s.pose("Idle", s.animator.time + 0.01f));
        assertThat(Dummy.furthest(idle, before)).as("gone after it has played").isLessThan(1e-3f);
    }

    @Test
    void playStartsAgainAndTakingTheClipAwayFadesOut() {
        s.animator.clip = "Idle";
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("upper"));
        upper.play(SHOOT);
        upper.fadeIn = 0f;
        s.frame(0.3f);
        upper.play(SHOOT);
        s.frame(0.1f);
        assertSame(s.shown, s.pose(SHOOT, 0.1f), true);
        upper.clip = null;
        upper.fadeOut = 0.2f;
        s.frame(0.1f);
        float half = Dummy.furthest(Dummy.positions(s.shown), Dummy.positions(s.pose("Idle", 0.5f)));
        assertThat(half).isGreaterThan(0.05f);
        s.frame(0.1f);
        assertThat(Dummy.furthest(Dummy.positions(s.shown), Dummy.positions(s.pose("Idle", 0.6f)))).isLessThan(1e-3f);
    }

    @Test
    void aBoneIsAMaskTooAndAnUnknownOneShowsNothing() {
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("spine"));
        upper.clip = SHOOT;
        upper.loop = true;
        upper.fadeIn = 0f;
        s.frame(0.1f);
        assertSame(s.shown, s.pose(SHOOT, 0.1f), true);
        upper.mask = "wings";
        s.frame(0.1f);
        assertSame(s.shown, s.pose(RUN, 0.2f), true);
        upper.mask = null;
        s.frame(0.1f);
        assertSame(s.shown, s.pose(SHOOT, 0.3f), false);
    }
}
