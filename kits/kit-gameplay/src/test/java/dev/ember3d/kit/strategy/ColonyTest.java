package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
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
}
