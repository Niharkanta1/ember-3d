package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.save.SaveData;
import org.junit.jupiter.api.Test;

/** People who live by themselves (F3-149, criteria 2 and 4). */
class ColonyTest {

    @Test
    void withFoodAndBedsNobodyIsInNeed() {
        ColonyWorld v = new ColonyWorld().village(12);
        v.hours(24f);
        float[] least = {1f, 1f, 1f};
        for (int i = 0; i < 9 * 24; i++) {
            v.hours(1f);
            for (int p = 0; p < 12; p++) {
                Colonist c = v.c(v.people.get(p));
                least[0] = Math.min(least[0], c.food);
                least[1] = Math.min(least[1], c.rest);
                least[2] = Math.min(least[2], c.joy);
            }
        }
        assertThat(least[0]).isGreaterThan(0.1f);
        assertThat(least[1]).isGreaterThan(0.05f);
        assertThat(least[2]).isGreaterThan(0.05f);
        assertThat(v.notice(Notice.Kind.FOOD_LOW)).isFalse();
        assertThat(v.notice(Notice.Kind.HUNGRY)).isFalse();
    }

    @Test
    void withoutAFarmTheNoticesSaySoFirstAndTheyLeaveInTheEnd() {
        ColonyWorld v = new ColonyWorld();
        v.e.stocks.of(1).add("bread", 8);
        for (int i = 0; i < 4; i++) {
            v.person(26f + i, 33f);
        }
        float said = Float.MAX_VALUE;
        float starved = Float.MAX_VALUE;
        for (int h = 0; h < 24 * 6; h++) {
            v.hours(1f);
            said = v.notice(Notice.Kind.FOOD_LOW) ? Math.min(said, h) : said;
            IntArray left = v.w.world.family(Colonist.class).entities();
            for (int i = 0; i < left.size; i++) {
                starved = v.c(left.get(i)).food <= 0f ? Math.min(starved, h) : starved;
            }
        }
        assertThat(said).isLessThan(starved - 6f);
        assertThat(starved).isLessThan(200f);
        assertThat(v.w.world.family(Colonist.class).size()).as("they left").isZero();
    }

    @Test
    void tenDaysEndTheSameAtEachSpeed() {
        String[] ends = new String[2];
        for (int run = 0; run < 2; run++) {
            ColonyWorld v = new ColonyWorld().village(10);
            v.e.stocks.of(1).add("wood", 60);
            v.place("mill", 20, 34);
            v.w.time.setTimeScale(run == 0 ? 1f : 3f);
            v.w.ticks(10 * 24 * 60 / 4 * 60);
            StringBuilder b = new StringBuilder(v.w.time.fixedTick() + ":");
            for (String good : v.e.types.resources()) {
                b.append(' ').append(good).append(' ').append(v.e.stocks.of(1).get(good));
            }
            for (int i = 0; i < 10; i++) {
                b.append(' ').append(v.c(v.people.get(i)).food).append(' ').append(v.x(v.people.get(i)));
            }
            ends[run] = b.toString();
        }
        assertThat(ends[1]).isEqualTo(ends[0]);
        assertThat(ends[0]).contains("plank 60");
    }

    /** What {@link JobBoard#save} and {@link ColonistSystem#save} write has every single thing in it (F3-152). */
    @Test
    void nothingIsLostInASaveInTheMiddleOfWork() {
        ColonyWorld v = new ColonyWorld().village(10);
        v.e.stocks.of(1).add("wood", 60);
        v.place("mill", 20, 34);
        for (int hour = 0; hour < 48; hour++) {
            v.hours(1f);
            ColonyWorld n = new ColonyWorld().village(10);
            n.place("mill", 20, 34);
            n.e.stocks.of(1).set("bread", v.e.stocks.of(1).get("bread"));
            IntArray from = new IntArray(v.w.world.family(Workplace.class).entities());
            IntArray to = new IntArray(n.w.world.family(Workplace.class).entities());
            from.sort();
            to.sort();
            for (int i = 0; i < from.size; i++) {
                SaveData d = new SaveData();
                v.board.save(from.get(i), d);
                n.board.load(to.get(i), SaveData.parse(d.toJson()));
                Workplace was = v.w.world.get(from.get(i), Workplace.class);
                Workplace is = n.w.world.get(to.get(i), Workplace.class);
                assertThat(is.made("plank")).isEqualTo(was.made("plank"));
                int used = 0;
                for (Job job : v.board.jobs()) {
                    used += job.taker() != null && job.kind().equals("craft")
                            && job.place().entity(v.w.world) == from.get(i) ? 1 : 0;
                }
                assertThat(is.has("wood")).as("hour %s", hour).isEqualTo(was.has("wood") + used);
            }
            for (int i = 0; i < 10; i++) {
                SaveData d = new SaveData();
                v.colonists.save(v.people.get(i), d);
                n.colonists.load(n.people.get(i), SaveData.parse(d.toJson()));
                Colonist was = v.c(v.people.get(i));
                Colonist is = n.c(n.people.get(i));
                assertThat(is.food).isEqualTo(was.food);
                assertThat(is.carried).isEqualTo(was.carried);
                assertThat(is.state == Colonist.State.SLEEPING).isEqualTo(was.state == Colonist.State.SLEEPING);
            }
            n.hours(1f);
        }
    }

    @Test
    void nobodyWorksInAClosedField() {
        ColonyWorld v = new ColonyWorld().village(6);
        IntArray places = v.w.world.family(Workplace.class).entities();
        for (int i = 0; i < places.size; i++) {
            Workplace w = v.w.world.get(places.get(i), Workplace.class);
            w.closed = w.recipe.equals("wheat");
        }
        v.hours(24f);
        assertThat(v.e.stocks.of(1).get("wheat")).isZero();
        assertThat(v.notice(Notice.Kind.NO_WORKERS)).isFalse();
    }
}
