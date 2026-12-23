package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.selection.Order;
import org.junit.jupiter.api.Test;

/** Workers who gather (F3-148, criterion 1). */
class GatherTest {

    private final EconomyWorld e = new EconomyWorld();

    @Test
    void tenWorkersEmptyThreeNodesAndNothingIsLost() {
        e.buildings.place(e.types.building("keep"), 28, 28, 0, 1);
        int first = e.node("wood", 57, 20.5f, 20.5f);
        e.node("wood", 40, 23.5f, 19.5f);
        e.node("wood", 63, 20.5f, 24.5f);
        int gold = e.node("gold", 30, 40.5f, 40.5f);
        IntArray ten = new IntArray();
        for (int i = 0; i < 10; i++) {
            ten.add(e.worker(1, 25f + i % 5, 25f + i / 5));
        }
        e.w.steps(2);
        assertThat(e.w.grid.isWalkable(20, 20)).isFalse();
        e.gather(ten, first);
        int s = 0;
        while (e.w.done.size < 10 && s < 12000) {
            e.w.steps(60);
            s += 60;
        }
        assertThat(e.stocks.of(1).get("wood")).isEqualTo(160);
        assertThat(e.stocks.of(1).get("gold")).isZero();
        assertThat(e.w.done.size).isEqualTo(10);
        assertThat(e.w.world.isAlive(first)).isFalse();
        assertThat(e.w.world.isAlive(gold)).isTrue();
        assertThat(e.w.grid.isWalkable(20, 20)).isTrue();
    }

    @Test
    void whatTheyCarryIsBroughtBeforeAnotherKindAndWaitsForRoom() {
        e.buildings.place(e.types.building("keep"), 28, 28, 0, 1);
        int wood = e.node("wood", 100, 24.5f, 30.5f);
        int gold = e.node("gold", 100, 35.5f, 30.5f);
        IntArray one = IntArray.with(e.worker(1, 26f, 30f));
        e.gather(one, wood);
        e.w.steps(100);
        Gatherer g = e.w.world.get(one.first(), Gatherer.class);
        assertThat(g.carried).isBetween(1, 9);
        int carried = g.carried;
        int taken = 100 - e.w.world.get(wood, ResourceNode.class).left;
        assertThat(taken).isEqualTo(carried);
        e.gather(one, gold);
        e.w.steps(900);
        assertThat(e.stocks.of(1).get("wood")).isEqualTo(carried);
        assertThat(e.stocks.of(1).get("gold")).isPositive();

        e.stocks.of(1).setLimit("gold", e.stocks.of(1).get("gold") + 3);
        e.w.steps(900);
        assertThat(e.stocks.of(1).get("gold")).isEqualTo(e.stocks.of(1).limit("gold"));
        assertThat(100 - e.w.world.get(gold, ResourceNode.class).left)
                .isEqualTo(e.stocks.of(1).get("gold") + g.carried);
        e.w.orders.give(one, Order.of(GatherSystem.DELIVER), false);
        e.stocks.of(1).setLimit("gold", 1000);
        e.w.steps(300);
        assertThat(g.carried).isZero();
        assertThat(e.w.done.size).isEqualTo(1);
    }
}
