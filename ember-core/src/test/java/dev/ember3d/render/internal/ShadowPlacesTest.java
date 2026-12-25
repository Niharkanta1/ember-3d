package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** F3-155, criterion 4: the lamps that matter most get a shadow, and none flickers. */
class ShadowPlacesTest {

    private static final float FRAME = 1f / 60f;
    private final ShadowPlaces places = new ShadowPlaces(8);

    private void frame(float[] scores, boolean now) {
        places.begin();
        for (int i = 0; i < scores.length; i++) {
            places.offer(100 + i, scores[i]);
        }
        places.assign(8, FRAME, now);
    }

    @Test
    void theEightThatMatterMostGetThem() {
        float[] scores = new float[20];
        for (int i = 0; i < 20; i++) {
            scores[i] = 1f + (i * 7) % 20;
        }
        frame(scores, false);
        for (int i = 0; i < 20; i++) {
            boolean has = places.place(100 + i) != ShadowPlaces.NONE;
            assertThat(has).as("lamp of score " + scores[i]).isEqualTo(scores[i] > 12f);
            assertThat(!has || places.strength(places.place(100 + i)) == 1f).isTrue();   // there from the start
        }
    }

    @Test
    void lampsThatMatterAboutTheSameDoNotSwap() {
        Random random = new Random(155);
        float[] scores = new float[20];
        int changes = 0;
        int[] had = new int[20];
        for (int f = 0; f < 600; f++) {
            for (int i = 0; i < 20; i++) {
                scores[i] = 1f + 0.2f * random.nextFloat();
            }
            frame(scores, false);
            for (int i = 0; i < 20; i++) {
                int place = places.place(100 + i);
                changes += f > 0 && place != had[i] ? 1 : 0;
                had[i] = place;
            }
        }
        assertThat(changes).isZero();
    }

    @Test
    void whenAnotherMattersMoreItsShadowComesAsTheOldOneGoes() {
        float[] scores = new float[9];
        java.util.Arrays.fill(scores, 1f);
        scores[8] = 0.5f;
        frame(scores, false);
        assertThat(places.place(108)).isEqualTo(ShadowPlaces.NONE);
        scores[8] = 2f;
        float[] last = new float[8];
        for (int p = 0; p < 8; p++) {
            last[p] = places.strength(p);
        }
        int[] holders = new int[8];
        for (int f = 0; f < 60; f++) {
            for (int p = 0; p < 8; p++) {
                holders[p] = places.holder(p);
            }
            frame(scores, false);
            for (int p = 0; p < 8; p++) {
                float s = places.strength(p);
                float before = holders[p] == places.holder(p) ? last[p] : 0f;   // the old one had gone
                assertThat(Math.abs(s - before)).isLessThan(0.08f);
                last[p] = s;
            }
        }
        assertThat(places.strength(places.place(108))).isEqualTo(1f);
        frame(new float[] {5f}, true);
        assertThat(places.place(100)).isNotEqualTo(ShadowPlaces.NONE);
        assertThat(places.place(108)).isEqualTo(ShadowPlaces.NONE);
    }

    @Test
    void aNearLampMattersMoreThanAFarOne() {
        assertThat(ShadowPlaces.score(10f, 1f, 10f, 2f)).isGreaterThan(ShadowPlaces.score(10f, 1f, 10f, 20f));
        assertThat(ShadowPlaces.score(10f, 3f, 10f, 5f)).isGreaterThan(ShadowPlaces.score(20f, 1f, 10f, 5f));
    }
}
