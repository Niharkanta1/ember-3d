package dev.ember3d.kit.selection;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.Health;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Orders in turn (F3-145, criteria 3 and 4). */
class OrderQueueTest {

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time = new TimeState(1f / 60f);
    private final Orders orders = new Orders(world, events);
    private final List<String> log = new ArrayList<>();
    private final int unit = world.create();
    private final OrderQueue q = world.add(unit, new OrderQueue());

    OrderQueueTest() {
        world.addSystem(orders);
        events.on(OrderGiven.class, e -> log.add("given " + e.order().kind() + " " + e.units()));
        events.on(OrderDone.class, e -> log.add("done " + e.order().kind()));
        events.on(OrderFailed.class, e -> log.add("failed " + e.order().kind()));
    }

    @Test
    void ordersWaitAndANewOneEndsThem() {
        orders.give(unit, Order.at(Order.MOVE, 1f, 1f), false);
        orders.give(unit, Order.at(Order.PATROL, 2f, 2f), true);
        orders.give(unit, Order.of(Order.HOLD), true);
        assertThat(q.is(Order.MOVE)).isTrue();
        int serial = q.serial();
        orders.done(unit);
        assertThat(q.is(Order.PATROL)).isTrue();
        assertThat(q.serial()).isGreaterThan(serial);
        assertThat(q.waiting()).isEqualTo(1);
        orders.give(unit, Order.at(Order.MOVE, 3f, 3f), false);
        assertThat(q.now().x()).isEqualTo(3f);
        assertThat(q.waiting()).isZero();
        orders.give(unit, Order.of(Order.STOP), true);
        assertThat(q.now()).isNull();
        orders.done(unit);   // nothing to end
        assertThat(log).containsExactly("given move 1", "given patrol 1", "given hold 1", "done move", "given move 1",
                "given stop 1");
    }

    @Test
    void aFullQueueTakesNoMore() {
        for (int i = 0; i < 12; i++) {
            orders.give(unit, Order.at(Order.MOVE, i, 0f), true);
        }
        assertThat(q.waiting()).isEqualTo(OrderQueue.MOST);
        assertThat(log).hasSize(9);
    }

    @Test
    void anOrderWhoseTargetDiesFails() {
        int destroyed = world.create();
        int killed = world.create();
        world.add(killed, new Health());
        orders.give(unit, Order.to(Order.ATTACK, world.ref(destroyed), 0f, 0f), false);
        orders.give(unit, Order.to(Order.ATTACK, world.ref(killed), 0f, 0f), true);
        orders.give(unit, Order.at(Order.MOVE, 5f, 0f), true);
        world.runPhase(Phase.FIXED, time);
        assertThat(q.is(Order.ATTACK)).isTrue();
        world.destroy(destroyed);
        world.runPhase(Phase.FIXED, time);
        assertThat(q.now().target().entity(world)).isEqualTo(killed);
        world.get(killed, Health.class).dead = true;
        world.runPhase(Phase.FIXED, time);
        assertThat(q.is(Order.MOVE)).isTrue();
        assertThat(log).endsWith("failed attack", "failed attack");
    }

    @Test
    void whoCannotDoItWalksThere() {
        orders.only("gather", Health.class);
        int worker = world.create();
        world.add(worker, new Health());
        OrderQueue w = world.add(worker, new OrderQueue());
        orders.give(IntArray.with(unit, worker), Order.at("gather", 4f, 5f), false);
        assertThat(w.is("gather")).isTrue();
        assertThat(q.is(Order.MOVE)).isTrue();
        assertThat(q.now().z()).isEqualTo(5f);
    }
}
