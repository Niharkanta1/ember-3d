package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What is painted in a tile map at one moment (F3-110): a group for each cell and each edge between two, and the
 * pieces set by hand. Never changed; {@link #paint} makes another that shares the chunks it does not touch.
 */
final class TileState {

    static final int SIZE = 16;
    static final int FAR = 8000;
    /** Cells, walls along X on a cell's -Z edge, and walls along Z on its -X edge; as in the file. */
    static final int CELLS = 0;
    static final int WALLS_X = 1;
    static final int WALLS_Z = 2;

    /** One cell, or one edge of it. */
    record Place(int layer, int x, int z, int storey) {
        Place on(int otherStorey) {
            return new Place(layer, x, z, otherStorey);
        }
    }

    /** A piece set by hand. @param turn quarter turns */
    record Fixed(String piece, int turn) {
    }

    record Key(int x, int z, int storey) {
    }

    /** Not changed any more once a state has it. */
    static final class Chunk {
        final byte[][] layers = new byte[3][SIZE * SIZE];
        final Map<Integer, Fixed> fixed = new HashMap<>();

        private Chunk copy() {
            Chunk out = new Chunk();
            for (int i = 0; i < 3; i++) {
                System.arraycopy(layers[i], 0, out.layers[i], 0, SIZE * SIZE);
            }
            out.fixed.putAll(fixed);
            return out;
        }

        boolean isEmpty() {
            for (byte[] layer : layers) {
                for (byte b : layer) {
                    if (b != 0) {
                        return false;
                    }
                }
            }
            return true;
        }

        int group(int layer, int at) {
            return layers[layer][at] & 0xff;
        }

        Fixed fixed(int layer, int at) {
            return fixed.get(layer << 8 | at);
        }
    }

    /** The asset ID of the tile set. */
    final String set;
    /** The names of groups; number n is the entry n - 1. It only grows. */
    final List<String> groups;
    final Map<Key, Chunk> chunks;

    private TileState(String set, List<String> groups, Map<Key, Chunk> chunks) {
        this.set = set;
        this.groups = groups;
        this.chunks = chunks;
    }

    static TileState empty(String set) {
        return new TileState(Objects.requireNonNull(set, "set"), List.of(), Map.of());
    }

    private static Key key(Place p) {
        return new Key(p.x >> 4, p.z >> 4, p.storey);
    }

    private static int at(Place p) {
        return (p.z & 15) << 4 | p.x & 15;
    }

    /** The name of the group painted there, or null. */
    String group(Place p) {
        Chunk c = chunks.get(key(p));
        int number = c == null ? 0 : c.group(p.layer, at(p));
        return number == 0 ? null : groups.get(number - 1);
    }

    /** The piece set there by hand, or null. */
    Fixed fixed(Place p) {
        Chunk c = chunks.get(key(p));
        return c == null ? null : c.fixed(p.layer, at(p));
    }

    static Place place(Key key, int layer, int at) {
        return new Place(layer, key.x * SIZE + (at & 15), key.z * SIZE + (at >> 4), key.storey);
    }

    /** Is told each place that has something. */
    interface Visitor {
        void painted(Place place, String group, Fixed fixed);
    }

    void each(Visitor visitor) {
        chunks.forEach((key, chunk) -> {
            for (int layer = 0; layer < 3; layer++) {
                for (int at = 0; at < SIZE * SIZE; at++) {
                    int number = chunk.group(layer, at);
                    if (number != 0) {
                        visitor.painted(place(key, layer, at), groups.get(number - 1), chunk.fixed(layer, at));
                    }
                }
            }
        });
    }

    /** How many cells have a floor or block. */
    int cells() {
        int[] out = new int[1];
        each((place, group, fixed) -> out[0] += place.layer == CELLS ? 1 : 0);
        return out[0];
    }

    /** The storeys that have something, the lowest first. */
    List<Integer> storeys() {
        return chunks.keySet().stream().map(Key::storey).distinct().sorted().toList();
    }

    /** The places of one chunk that differ from another state's, both of the same groups by name. */
    void different(TileState other, java.util.function.Consumer<Place> each) {
        Map<Key, Chunk> all = new HashMap<>(chunks);
        other.chunks.forEach(all::putIfAbsent);
        for (Key key : all.keySet()) {
            Chunk a = chunks.get(key);
            Chunk b = other.chunks.get(key);
            if (a == b) {
                continue;
            }
            for (int layer = 0; layer < 3; layer++) {
                for (int at = 0; at < SIZE * SIZE; at++) {
                    Place p = place(key, layer, at);
                    if (!Objects.equals(group(p), other.group(p)) || !Objects.equals(fixed(p), other.fixed(p))) {
                        each.accept(p);
                    }
                }
            }
        }
    }

    boolean sameAs(TileState other) {
        boolean[] same = {set.equals(other.set)};
        if (same[0]) {
            different(other, p -> same[0] = false);
        }
        return same[0];
    }

    /** How many chunks another state does not share. */
    int ownChunks(TileState other) {
        int out = 0;
        for (Map.Entry<Key, Chunk> each : chunks.entrySet()) {
            out += other.chunks.get(each.getKey()) == each.getValue() ? 0 : 1;
        }
        return out;
    }

    TileState withSet(String now) {
        return new TileState(now, groups, chunks);
    }

    /** With another name for a group that its tile set calls otherwise now. */
    TileState withGroup(String name, String now) {
        List<String> out = new ArrayList<>(groups);
        out.replaceAll(g -> g.equals(name) ? now : g);
        return new TileState(set, List.copyOf(out), chunks);
    }

    Painter paint() {
        return new Painter(this);
    }

    /** Makes a changed copy. */
    static final class Painter {
        private final TileState from;
        private final List<String> groups;
        private final Map<Key, Chunk> chunks;
        private final Map<Key, Chunk> own = new HashMap<>();

        private Painter(TileState from) {
            this.from = from;
            groups = new ArrayList<>(from.groups);
            chunks = new HashMap<>(from.chunks);
        }

        private Chunk own(Key key) {
            return own.computeIfAbsent(key, k -> {
                Chunk old = chunks.get(k);
                Chunk now = old == null ? new Chunk() : old.copy();
                chunks.put(k, now);
                return now;
            });
        }

        String group(Place p) {
            Chunk c = chunks.get(key(p));
            int number = c == null ? 0 : c.group(p.layer, at(p));
            return number == 0 ? null : groups.get(number - 1);
        }

        /**
         * Paints a place, or clears it with null. A piece set by hand stays where the group is the same already, so
         * that a room drawn against another keeps its door.
         */
        Painter set(Place p, String group) {
            if (Math.abs(p.x) > FAR || Math.abs(p.z) > FAR || Math.abs(p.storey) > FAR
                    || Objects.equals(group(p), group)) {
                return this;
            }
            Chunk c = own(key(p));
            c.fixed.remove(p.layer << 8 | at(p));
            c.layers[p.layer][at(p)] = (byte) number(group);
            return this;
        }

        private int number(String group) {
            if (group == null) {
                return 0;
            }
            int at = groups.indexOf(group);
            if (at < 0) {
                if (groups.size() == 255) {
                    throw new IllegalStateException("a tile map has at most 255 groups");
                }
                groups.add(group);
                at = groups.size() - 1;
            }
            return at + 1;
        }

        /** Sets a piece by hand where something is painted, or with null gives the place back to the rules. */
        Painter fix(Place p, Fixed piece) {
            if (group(p) == null || Objects.equals(chunks.get(key(p)).fixed(p.layer, at(p)), piece)) {
                return this;
            }
            Map<Integer, Fixed> fixed = own(key(p)).fixed;
            if (piece == null) {
                fixed.remove(p.layer << 8 | at(p));
            } else {
                fixed.put(p.layer << 8 | at(p), piece);
            }
            return this;
        }

        TileState done() {
            if (own.isEmpty()) {
                return from;
            }
            own.forEach((key, chunk) -> {
                if (chunk.isEmpty()) {
                    chunks.remove(key);
                }
            });
            return new TileState(from.set, List.copyOf(groups), Map.copyOf(chunks));
        }
    }
}
