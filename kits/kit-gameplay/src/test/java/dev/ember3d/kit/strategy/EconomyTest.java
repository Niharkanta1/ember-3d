package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The books are right after a thousand things at random (F3-148, criterion 2). */
class EconomyTest {

    private final EconomyWorld e = new EconomyWorld();
    private int wood = 5000;
    private int gold = 5000;

    private void paid(Price price, int sign) {
        wood -= sign * price.of("wood");
        gold -= sign * price.of("gold");
    }

    @Test
    void nothingIsPaidTwiceOrLost() {
        Random random = new Random(148);
        Stock stock = e.stocks.of(1);
        stock.add("wood", wood);
        stock.add("gold", gold);
        e.buildings.place(e.types.building("keep"), 28, 28, 0, 1);
        e.w.steps(1);
        String[] names = {"barracks", "store", "wall", "tower"};
        IntArray own = new IntArray();
        IntArray workers = new IntArray();
        for (int i = 0; i < 6; i++) {
            workers.add(e.worker(1, 34f, 28f + i));
        }
        int[] did = new int[6];
        for (int i = 0; i < 1000; i++) {
            own.clear();
            e.buildings.of(1, own);
            int what = random.nextInt(6);
            int b = own.get(what == 3 || random.nextInt(3) == 0 ? 0 : random.nextInt(own.size));   // 0: the keep
            boolean keep = e.buildings.type(b).name().equals("keep");
            Production p = e.w.world.get(b, Production.class);
            if (what <= 1) {
                BuildingType type = e.types.building(names[random.nextInt(names.length)]);
                boolean may = stock.has(type.price());
                int site = e.buildings.tryPlace(type, 16 + random.nextInt(28), 16 + random.nextInt(28),
                        random.nextInt(4), 1);
                if (site != World.NONE) {
                    assertThat(may).isTrue();
                    paid(type.price(), 1);
                    e.build(workers, site);
                    did[0]++;
                }
            } else if (what == 2) {
                String unit = random.nextBoolean() ? "worker" : "soldier";
                if (e.production.tryQueue(b, unit)) {
                    paid(e.types.unit(unit).price(), 1);
                    did[1]++;
                }
            } else if (what == 3 && p != null && p.size() > 0) {
                int index = random.nextInt(p.size());
                paid(index == 0 ? p.get(0).price().share(1f - p.progress()) : p.get(index).price(), -1);
                assertThat(e.production.cancel(b, index)).isTrue();
                did[2]++;
            } else if (what == 4 && !e.buildings.finished(b)) {
                float progress = e.w.world.get(b, Construction.class).progress;
                paid(e.buildings.type(b).price().share(1f - progress), -1);
                assertThat(e.buildings.cancel(b)).isTrue();
                assertThat(e.buildings.cancel(b)).as("only once").isFalse();
                did[3]++;
            } else if (what == 5 && !keep && random.nextInt(3) == 0) {
                for (int q = 0; p != null && q < p.size(); q++) {
                    paid(q == 0 ? p.get(0).price().share(1f - p.progress()) : p.get(q).price(), -1);
                }
                e.health.kill(b, World.NONE);
                e.w.world.destroy(b);
                did[4]++;
            }
            e.buildings.end();   // the money comes back at once, not at the end of the step
            assertThat(stock.get("wood")).as("after %s", i).isEqualTo(wood);
            assertThat(stock.get("gold")).as("after %s", i).isEqualTo(gold);
            e.w.steps(random.nextInt(40));
        }
        for (int i = 0; i < 5; i++) {
            assertThat(did[i]).as("kind %s", i).isGreaterThan(20);
        }
        own.clear();
        e.buildings.of(1, own);
        for (int i = 0; i < own.size; i++) {
            if (e.w.world.has(own.get(i), Construction.class)) {
                e.buildings.cancel(own.get(i));
            } else {
                e.w.world.destroy(own.get(i));
            }
        }
        e.w.steps(2);
        for (int z = 1; z < 59; z++) {
            for (int x = 1; x < 59; x++) {
                assertThat(e.w.grid.isWalkable(x, z)).as("%s %s is open again", x, z).isTrue();
            }
        }
    }
}
