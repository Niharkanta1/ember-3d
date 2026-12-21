package dev.ember3d.kit.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.ai.WalkerAtLink;
import dev.ember3d.kit.ai.WayKind;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavLinkKind;
import dev.ember3d.nav.NavMesh;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Walkers over links, alone and in a crowd (F3-100, criterion 3). */
class WalkerLinksTest {

    private static final Vector3 START = new Vector3(-5f, 0f, 1f);

    /** Two floors with a gap of 0.8 m between them that a jump crosses, and a drop from the second. */
    private static MeshLevel gap() {
        return new MeshLevel().floor(-8f, 0f, -4f, 0f, 4f).floor(0.8f, 0f, -4f, 8f, 4f)
                .floor(8f, -2f, -4f, 16f, 4f)
                .link(new Vector3(-1f, 0f, 0f), new Vector3(1.8f, 0f, 0f), NavLinkKind.JUMP, 7)
                .link(new Vector3(7.2f, 0f, 0f), new Vector3(8.8f, -2f, 0f), NavLinkKind.DROP, 8);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void itJumpsByItselfAndLandsAtTheOtherEnd(boolean inCrowd) {
        MeshLevel level = gap();
        MeshWalkers w = new MeshWalkers(level.build(), level);
        int e = w.walker(START, inCrowd);
        w.of(e).goTo(new Vector3(13f, -2f, -1f));
        Vector3 landed = null;
        boolean jumping = false;
        float highest = 0f;
        boolean dropped = false;
        for (int i = 0; i < 60 * 20 && w.of(e).state != Walker.State.ARRIVED; i++) {
            w.step();
            assertThat(w.at(e).y).as("not into the gap: %s", w.at(e)).isGreaterThan(-2.01f);
            highest = Math.max(highest, w.at(e).y);
            if (jumping && w.of(e).at != WayKind.JUMP && landed == null) {
                landed = w.at(e).cpy();
            }
            jumping = w.of(e).at == WayKind.JUMP;
            dropped |= w.of(e).at == WayKind.DROP;
        }
        assertThat(w.of(e).state).as("%s", w.at(e)).isEqualTo(Walker.State.ARRIVED);
        assertThat(w.jumps).as("one jump of kit.character").hasSize(1);
        assertThat(highest).isGreaterThan(1f);
        assertThat(landed).isNotNull();
        assertThat(landed.dst(1.8f, 0f, 0f)).isLessThan(0.4f);
        assertThat(dropped).isTrue();
        assertThat(w.links).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void atALadderItWaitsForTheGame(boolean inCrowd) {
        Vector3 foot = new Vector3(2.4f, 0f, 0f);
        Vector3 top = new Vector3(3.6f, 3f, 0f);
        MeshLevel level = new MeshLevel().floor(-8f, 0f, -4f, 8f, 4f).box(3f, 0f, -4f, 8f, 3f, 4f)
                .link(foot, top, NavLinkKind.LADDER, 42);
        MeshWalkers w = new MeshWalkers(level.build(), level);
        int e = w.walker(START, inCrowd);
        w.of(e).goTo(new Vector3(6.5f, 3f, 2f));
        for (int i = 0; i < 60 * 8; i++) {
            w.step();
        }
        assertThat(w.links).hasSize(1);
        WalkerAtLink at = w.links.get(0);
        assertThat(at.entity()).isEqualTo(e);
        assertThat(at.kind()).isEqualTo(WayKind.LADDER);
        assertThat(at.linkId()).isEqualTo(42);
        assertThat(at.start().dst(foot)).isLessThan(0.4f);
        assertThat(at.end().dst(top)).isLessThan(0.4f);
        assertThat(w.at(e).dst(foot)).as("it stands there: %s", w.at(e)).isLessThan(0.6f);
        assertThat(w.of(e).onLink()).isTrue();

        w.at(e).set(top);   // the game has climbed it up
        assertThat(w.until(e, Walker.State.ARRIVED, 5f)).as("%s", w.at(e)).isPositive();
        assertThat(w.links).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anOpenedDoorIsWalkedThrough(boolean inCrowd) {
        MeshLevel level = new MeshLevel().floor(-8f, 0f, -4f, 0f, 4f).floor(0f, 0f, -4f, 8f, 4f)
                .box(0f, 0f, -4f, 0.4f, 3f, -0.8f).box(0f, 0f, 0.8f, 0.4f, 3f, 4f)
                .link(new Vector3(-0.9f, 0f, 0f), new Vector3(1.3f, 0f, 0f), NavLinkKind.DOOR, 5);
        NavMesh mesh = level.build();
        mesh.setArea(new BoundingBox(new Vector3(-0.2f, -1f, -0.9f),
                new Vector3(0.6f, 1f, 0.9f)), NavAreas.NONE);
        MeshWalkers w = new MeshWalkers(mesh, level);
        int e = w.walker(START, inCrowd);
        w.of(e).goTo(new Vector3(5f, 0f, 0f));
        for (int i = 0; i < 180; i++) {
            w.step();
        }
        assertThat(w.links).hasSize(1);
        assertThat(w.at(e).x).as("before the shut door").isLessThan(0f);
        w.of(e).finishLink();
        assertThat(w.until(e, Walker.State.ARRIVED, 8f)).as("%s", w.at(e)).isPositive();
    }
}
