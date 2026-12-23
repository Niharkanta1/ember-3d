package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Team;
import org.junit.jupiter.api.Test;

/** Jobs that are put up, taken and done (F3-149, criteria 1 and 3). */
class JobBoardTest {

    private final ColonyWorld v = new ColonyWorld();

    private int all(String good) {
        int n = v.e.stocks.of(1).get(good);
        IntArray places = v.w.world.family(Workplace.class).entities();
        for (int i = 0; i < places.size; i++) {
            Workplace w = v.w.world.get(places.get(i), Workplace.class);
            n += w.has(good) + w.made(good);
        }
        IntArray heaps = v.w.world.family(Heap.class).entities();
        for (int i = 0; i < heaps.size; i++) {
            Heap h = v.w.world.get(heaps.get(i), Heap.class);
            n += h.kind.equals(good) ? h.amount : 0;
        }
        IntArray people = v.w.world.family(Colonist.class).entities();
        for (int i = 0; i < people.size; i++) {
            Colonist c = v.w.world.get(people.get(i), Colonist.class);
            n += c.kind.equals(good) ? c.carried : 0;
            if (c.job() != null && c.job().kind().equals("craft") && good.equals("wood")) {
                n += 1;   // under the saw
            }
        }
        return n;
    }

    @Test
    void everyPieceOfWoodBecomesOnePlankAlsoWhenWorkersDie() {
        v.village(10);
        v.place("mill", 20, 34);
        v.place("mill", 20, 38);
        v.e.stocks.of(1).add("wood", 100);
        int trees = 0;
        for (int i = 0; i < 6; i++) {
            int tree = v.e.node("wood", 25, 10.5f + 3 * i, 46.5f);
            v.w.world.add(tree, new Team()).id = -1;
            v.w.steps(i == 0 ? 1 : 0);
            v.board.mark(tree);
            trees += 25;
        }
        int[] done = new int[1];
        IntArray numbers = new IntArray();
        v.w.events.on(JobDone.class, d -> {
            assertThat(numbers.contains(d.number())).as("job %s twice", d.number()).isFalse();
            numbers.add(d.number());
            done[0] += d.kind().equals("craft") ? 1 : 0;
        });
        int planks = 0;
        for (int day = 0; day < 10; day++) {
            for (int part = 0; part < 6; part++) {
                v.hours(4f);
                int left = 0;
                IntArray nodes = v.w.world.family(ResourceNode.class).entities();
                for (int i = 0; i < nodes.size; i++) {
                    left += v.w.world.get(nodes.get(i), ResourceNode.class).left;
                }
                assertThat(all("wood") + all("plank") + left).as("day %s, part %s", day, part)
                        .isEqualTo(100 + trees);
            }
            if (day == 1 || day == 3) {   // two die at their work, and two come
                for (int i = 0, killed = 0; i < v.people.size && killed < 2; i++) {
                    int p = v.people.get(i);
                    if (v.w.world.isAlive(p) && v.c(p).job() != null) {
                        v.e.health.kill(p, World.NONE);
                        killed++;
                    }
                }
                v.person(30f, 34f);
                v.person(31f, 34f);
            }
            planks = v.e.stocks.of(1).get("plank");
        }
        assertThat(planks).isEqualTo(250);
        assertThat(done[0]).isEqualTo(250);
        assertThat(v.w.world.family(Heap.class).size()).isZero();
        assertThat(v.board.taken(Job.CARRY)).isLessThan(5);
    }

    @Test
    void aHigherPriorityMovesPeopleWithinAnHour() {
        v.village(8);
        for (int i = 0; i < 4; i++) {
            v.place("mill", 12 + 4 * i, 34);
        }
        v.e.stocks.of(1).add("wood", 400);
        v.board.setPriority("craft", 0);
        v.hours(3f);
        assertThat(v.board.taken("craft")).isZero();
        assertThat(v.board.open("craft") + v.board.open(Job.CARRY)).isPositive();
        v.board.setPriority("craft", 5);
        v.board.setPriority(Job.CARRY, 4);
        v.hours(1f);
        assertThat(v.board.taken("craft")).isGreaterThanOrEqualTo(3);
    }

    @Test
    void sitesArePutUpAndPostedJobsAreDone() {
        v.village(6);
        v.e.stocks.of(1).add("wood", 30);
        int site = v.e.buildings.tryPlace(v.e.types.building("bakery"), 14, 30, 0, 1);
        assertThat(site).isNotEqualTo(World.NONE);
        int well = v.place("fire", 40, 40);
        int number = v.board.post("bless", well, 1f, 5f);
        int never = v.board.post("bless", well, 0f, 1000f);
        IntArray numbers = new IntArray();
        v.w.events.on(JobDone.class, d -> numbers.add(d.number()));
        v.hours(5f);
        assertThat(v.e.buildings.finished(site)).isTrue();
        assertThat(numbers.contains(number)).isTrue();
        v.board.withdraw(never);
        v.w.steps(2);
        assertThat(v.board.open("bless") + v.board.taken("bless")).isZero();
        assertThat(v.board.open(Job.BUILD) + v.board.taken(Job.BUILD)).isZero();
    }

    @Test
    void mistakesInTheRecipesAreNamed() {
        assertThatThrownBy(() -> WorkTypes.parse(new JsonReader().parse(ColonyWorld.WORK.replace("\"wheat\": 2",
                "\"weat\": 2")), "work.json", v.e.types.resources()))
                .hasMessage("work.json: recipes.bread.in: no resource \"weat\"; there are "
                        + "[wood, wheat, bread, plank]");
        Colonist c = new Colonist();
        c.skills = "build 1.5, cook 0.7";
        assertThat(c.skill("cook")).isEqualTo(0.7f);
        assertThat(c.skill("build")).isEqualTo(1.5f);
        assertThat(c.skill("farm")).isEqualTo(1f);
    }
}
