package dev.ember3d.devtools.internal.editor;

import java.util.List;
import java.util.function.Consumer;

/**
 * Puts things over the ground (F3-116): each place of a net has at most one, a little beside it. The same places come
 * for the same numbers, so painting twice over a place does not make it fuller. Metres from the corner.
 */
final class Scatter {

    /**
     * What can be put.
     *
     * @param weight how often, against the others
     * @param spacing metres to the next of its kind
     * @param radius how thick it is on the ground, at size 1
     */
    record Kind(String name, float weight, float spacing, float small, float large, float radius, PlantRule rule) {
    }

    /** @param more numbers from 0 to 1 that belong to the place */
    record Place(Kind kind, float x, float z, float turn, float size, float[] more) {
    }

    /** Whether nothing else is too near. */
    interface Free {
        boolean at(float x, float z, Kind kind);
    }

    private static final int ROUNDS = 3;

    private Scatter() {
    }

    /**
     * @param density 0 to 1: how many of the places are taken
     * @param brush where, round (x, z); null for all of the ground
     * @param out is told each at once, so that {@code free} can count it
     */
    static void over(TerrainState ground, PlantGround places, List<Kind> kinds, int seed, float density,
            HeightBrush brush, float x, float z, Free free, Consumer<Place> out) {
        float cell = Float.MAX_VALUE;
        for (Kind kind : kinds) {
            cell = Math.min(cell, kind.spacing);
        }
        if (kinds.isEmpty()) {
            return;
        }
        cell = Math.max(0.25f, cell);
        float reach = brush == null ? 0f : brush.radius() * (brush.square() ? 1.42f : 1f);
        int x0 = brush == null ? 0 : Math.max(0, (int) Math.floor((x - reach) / cell));
        int z0 = brush == null ? 0 : Math.max(0, (int) Math.floor((z - reach) / cell));
        int x1 = (int) Math.floor((brush == null ? ground.sizeX() : Math.min(ground.sizeX(), x + reach)) / cell);
        int z1 = (int) Math.floor((brush == null ? ground.sizeZ() : Math.min(ground.sizeZ(), z + reach)) / cell);
        for (int i = 0; i < ROUNDS * (z1 - z0 + 1); i++) {   // the later rounds fill what is left between
            int cz = z0 + i % (z1 - z0 + 1);
            int round = i / (z1 - z0 + 1);
            for (int cx = x0; cx <= x1; cx++) {
                long h = mix((seed + round * 7919) * 0x9E3779B97F4A7C15L + cx * 0x632BE59BD9B4E019L
                        + cz * 0xD1B54A32D192ED03L);
                float px = (cx + 0.5f + (part(h, 16) - 0.5f) * 0.7f) * cell;
                float pz = (cz + 0.5f + (part(h, 32) - 0.5f) * 0.7f) * cell;
                float w = brush == null ? 1f : brush.weight(px - x, pz - z);
                if (part(h, 0) >= (round == 0 ? density : density * density) * w) {
                    continue;
                }
                Kind kind = choose(places, kinds, px, pz, h);
                if (kind == null || !free.at(px, pz, kind)) {
                    continue;
                }
                long more = mix(h);
                float size = kind.small + (kind.large - kind.small) * part(more, 0);
                out.accept(new Place(kind, px, pz, part(more, 16) * 360f, size,
                        new float[] {part(more, 32), part(more, 48)}));
            }
        }
    }

    /** By weight, of those that may stand there. */
    private static Kind choose(PlantGround places, List<Kind> kinds, float x, float z, long h) {
        float all = 0f;
        boolean[] fits = new boolean[kinds.size()];
        for (int i = 0; i < fits.length; i++) {
            Kind kind = kinds.get(i);
            fits[i] = kind.weight > 0f && places.fits(kind.rule, x, z, kind.radius * kind.large, kind.name.hashCode());
            all += fits[i] ? kind.weight : 0f;
        }
        float at = part(mix(h ^ 0x51ED2701L), 0) * all;
        for (int i = 0; i < fits.length; i++) {
            if (fits[i]) {
                at -= kinds.get(i).weight;
                if (at < 0f) {
                    return kinds.get(i);
                }
            }
        }
        return null;
    }

    private static long mix(long z) {
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    private static float part(long h, int from) {
        return (h >>> from & 0xffff) / 65_536f;
    }
}
