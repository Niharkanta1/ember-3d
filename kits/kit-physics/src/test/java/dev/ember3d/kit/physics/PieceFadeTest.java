package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.render.MaterialParams;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Pieces dissolve over the end of their life, never exceed the cap and are reused (F3-087, criterion 3). */
class PieceFadeTest {

    @Test
    void piecesDissolveOverTheEndOfTheirLifeAndThenGo() {
        try (Props p = new Props()) {
            p.settings.pieceLife = 2f;
            p.settings.fade = 0.5f;
            p.crate("crate", 1, "", "");
            p.breaks.breakProp(p.spawn("crate", 0f, 0.4f, 0f));
            p.step();
            int piece = p.pieces().get(0);
            p.seconds(1.2f);
            assertThat(p.world.get(piece, MaterialParams.class).getFloat(PropBreakSystem.AMOUNT)).isZero();
            p.seconds(0.55f);   // 0.25 s before the end
            assertThat(p.world.get(piece, MaterialParams.class).getFloat(PropBreakSystem.AMOUNT))
                    .isCloseTo(0.5f, within(0.08f));
            p.seconds(0.3f);
            assertThat(p.pieces()).isEmpty();
            assertThat(p.breaks.pieceCount()).isZero();
        }
    }

    @Test
    void neverMoreThanMaxPiecesTheOldestGoingFirst() {
        try (Props p = new Props()) {
            p.settings.maxPieces = 7;
            p.crate("crate", 1, "", "");
            for (int i = 0; i < 4; i++) {
                p.breaks.breakProp(p.spawn("crate", i * 3f, 0.4f, 0f));
                p.step();
                assertThat(p.pieces().size()).as("after break " + i).isLessThanOrEqualTo(7);
            }
            assertThat(p.breaks.pieceCount()).isEqualTo(7);
            assertThat(p.breaks.brokenCount()).isEqualTo(4);
            // 12 made, 7 kept: the first crate's three and two of the second's went first
            long fromFirst = p.pieces().stream().filter(e -> p.pos(e).x < 1.5f).count();
            long fromLast = p.pieces().stream().filter(e -> p.pos(e).x > 7.5f).count();
            assertThat(fromFirst).isZero();
            assertThat(fromLast).isEqualTo(3);
        }
    }

    @Test
    void piecesAreReusedFromTheirPoolSoBreakingAgainMakesNoNewEntities() {
        try (Props p = new Props()) {
            p.settings.pieceLife = 0.2f;
            p.settings.fade = 0.1f;
            p.crate("crate", 1, "", "");
            p.breaks.breakProp(p.spawn("crate", 0f, 0.4f, 0f));
            p.step();
            Set<Integer> firstRound = new HashSet<>(p.pieces());
            p.seconds(0.5f);
            assertThat(p.pieces()).isEmpty();
            p.breaks.breakProp(p.spawn("crate", 3f, 0.4f, 0f));
            p.step();
            List<Integer> secondRound = p.pieces();
            assertThat(secondRound).hasSize(3);
            assertThat(firstRound).containsAll(secondRound);
            assertThat(p.world.get(secondRound.get(0), MaterialParams.class).getFloat(PropBreakSystem.AMOUNT))
                    .as("fade reset").isZero();
        }
    }

    @Test
    void piecesMadeAheadServeTheFirstBreakWithoutNewEntities() {
        try (Props p = new Props()) {
            p.settings.warm = 4;
            p.crate("crate", 1, "", "");
            int crate = p.spawn("crate", 0f, 0.4f, 0f);
            p.step();   // seen: its pieces are made ahead at the flush
            int made = p.world.family(PropBreakSystem.Debris.class).size();
            assertThat(made).as("4 planks and 4 chips").isEqualTo(8);
            assertThat(p.pieces()).isEmpty();
            p.breaks.breakProp(crate);
            p.step();
            assertThat(p.pieces()).hasSize(3);
            assertThat(p.world.family(PropBreakSystem.Debris.class).size()).isEqualTo(made);
        }
    }
}
