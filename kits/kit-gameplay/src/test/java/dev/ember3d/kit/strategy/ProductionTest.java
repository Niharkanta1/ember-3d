package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.Test;

/** Buildings that make units (F3-148, criterion 4). */
class ProductionTest {

    private final EconomyWorld e = new EconomyWorld();
    private final int keep = e.buildings.place(e.types.building("keep"), 28, 28, 0, 1);
    private final int barracks = e.buildings.place(e.types.building("barracks"), 20, 20, 0, 1);
    private final Array<String> made = new Array<>();
    private final IntArray units = new IntArray();

    ProductionTest() {
        e.stocks.of(1).add("wood", 1000);
        e.stocks.of(1).add("gold", 1000);
        e.w.events.on(UnitMade.class, m -> {
            made.add(m.type());
            units.add(m.unit());
        });
    }

    @Test
    void theyAreMadeInOrderAndGoToTheGatheringPlace() {
        e.production.setPlace(barracks, 30.5f, 15.5f, null);
        assertThat(e.production.tryQueue(barracks, "soldier")).isTrue();
        assertThat(e.production.tryQueue(barracks, "worker")).isTrue();
        assertThat(e.production.tryQueue(barracks, "soldier")).isTrue();
        assertThat(e.production.check(keep, "soldier")).isEqualTo(Refusal.NOT_HERE);
        e.w.steps(170);
        assertThat(made.size).isZero();
        e.w.steps(320);
        assertThat(made).containsExactly("soldier", "worker", "soldier");
        e.w.steps(600);
        for (int i = 0; i < 3; i++) {
            assertThat(e.w.distance(units.get(i), 30.5f, 15.5f)).isLessThan(2.2f);
        }
        assertThat(e.w.done.size).isEqualTo(3);
    }

    @Test
    void theyWaitWhileThereIsNoRoom() {
        e.production.firstRoom = -5;   // with the keep there is room for 5
        for (int i = 0; i < 4; i++) {
            assertThat(e.production.tryQueue(barracks, "soldier")).isTrue();
        }
        e.w.steps(900);
        assertThat(made.size).isEqualTo(2);
        assertThat(e.production.used(1)).isEqualTo(4);
        assertThat(e.w.world.get(barracks, Production.class).waiting()).isTrue();
        e.w.world.get(units.first(), Health.class).max = 1;
        e.health.kill(units.first(), -1);
        e.w.steps(10);
        assertThat(made.size).isEqualTo(3);
        e.w.steps(400);
        assertThat(made.size).isEqualTo(3);
        e.production.firstRoom = 0;
        e.w.steps(10);
        assertThat(made.size).isEqualTo(4);
    }

    @Test
    void theQueueHoldsEightAndNewWorkersCanBeginToGather() {
        int node = e.node("wood", 50, 24.5f, 36.5f);
        e.w.steps(1);
        e.production.setPlace(keep, 24.5f, 36.5f, e.w.world.ref(node));
        for (int i = 0; i < 8; i++) {
            assertThat(e.production.tryQueue(keep, "worker")).isTrue();
        }
        assertThat(e.production.check(keep, "worker")).isEqualTo(Refusal.QUEUE_FULL);
        int wood = e.stocks.of(1).get("wood");
        e.w.steps(600);
        assertThat(e.stocks.of(1).get("wood")).isGreaterThan(wood);
    }
}
