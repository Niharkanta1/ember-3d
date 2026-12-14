package dev.ember3d.spike.s308;

import com.badlogic.gdx.utils.IntArray;
import java.util.ArrayList;
import java.util.List;

/**
 * Spike S3-08 (throwaway): one generated sector. Rooms (module, anchor cell, quarter turns, depth from the start,
 * role), connections between sockets, and exits. A socket is addressed as {@code room << 8 | socket}. {@link #hash}
 * is a 64-bit FNV-1a over every number of the layout: the golden value tests and devices compare.
 */
final class SectorLayout {

    static final int START = 0;
    static final int NORMAL = 1;
    static final int BOSS = 2;
    static final int TREASURE = 3;

    static final class Room {
        final int module;
        final int x;
        final int z;
        final int rotation;
        final int depth;
        final int tag;
        /** Per socket: a connection index, or one of the generator's OPEN, CAPPED, EXIT, EXIT_CANDIDATE. */
        final int[] links;

        Room(int module, int x, int z, int rotation, int depth, int tag, int sockets) {
            this.module = module;
            this.x = x;
            this.z = z;
            this.rotation = rotation;
            this.depth = depth;
            this.tag = tag;
            this.links = new int[sockets];
            java.util.Arrays.fill(links, SectorGenerator.OPEN);
        }
    }

    final long worldSeed;
    final int sx;
    final int sz;
    final int version;
    final List<Room> rooms = new ArrayList<>();
    /** Per connection: socket a, socket b, locked (1) or not (0), and two unused slots. */
    final List<int[]> connections = new ArrayList<>();
    final IntArray exits = new IntArray();
    int bossFallbacks;
    long hash;

    SectorLayout(long worldSeed, int sx, int sz, int version) {
        this.worldSeed = worldSeed;
        this.sx = sx;
        this.sz = sz;
        this.version = version;
    }

    int addRoom(int module, int x, int z, int rotation, int depth, int tag, int sockets) {
        rooms.add(new Room(module, x, z, rotation, depth, tag, sockets));
        return rooms.size() - 1;
    }

    Room room(int index) {
        return rooms.get(index);
    }

    int link(int socket) {
        return rooms.get(socket >> 8).links[socket & 0xff];
    }

    void setLink(int socket, int value) {
        rooms.get(socket >> 8).links[socket & 0xff] = value;
    }

    void connect(int a, int b, int locked) {
        int index = connections.size();
        connections.add(new int[] {a, b, 0, 0, locked});
        setLink(a, index);
        setLink(b, index);
    }

    /** Counts of each kind of socket end: connected, capped, exits. */
    int count(int link) {
        int n = 0;
        for (Room r : rooms) {
            for (int l : r.links) {
                if (link == 0 ? l >= 0 : l == link) {
                    n++;
                }
            }
        }
        return n;
    }

    void finish() {
        long h = 0xcbf29ce484222325L;
        h = fnv(h, version);
        h = fnv(h, (int) worldSeed);
        h = fnv(h, (int) (worldSeed >>> 32));
        h = fnv(h, sx);
        h = fnv(h, sz);
        h = fnv(h, rooms.size());
        for (Room r : rooms) {
            h = fnv(h, r.module);
            h = fnv(h, r.x);
            h = fnv(h, r.z);
            h = fnv(h, r.rotation);
            h = fnv(h, r.depth);
            h = fnv(h, r.tag);
            for (int l : r.links) {
                h = fnv(h, l);
            }
        }
        for (int[] c : connections) {
            h = fnv(h, c[0]);
            h = fnv(h, c[1]);
            h = fnv(h, c[4]);
        }
        for (int i = 0; i < exits.size; i++) {
            h = fnv(h, exits.get(i));
        }
        hash = h;
    }

    private static long fnv(long h, int value) {
        for (int i = 0; i < 4; i++) {
            h = (h ^ ((value >>> (i * 8)) & 0xff)) * 0x100000001b3L;
        }
        return h;
    }
}
