package dev.ember3d.kit.procgen;

/** FNV-1a over bytes of numbers and characters; independent of the JVM's string hashing. */
final class Fnv {
    long value = 0xcbf29ce484222325L;

    Fnv add(long v) {
        for (int i = 0; i < 8; i++) {
            value = (value ^ ((v >>> (i * 8)) & 0xff)) * 0x100000001b3L;
        }
        return this;
    }

    Fnv add(String s) {
        if (s == null) {
            return add(-1L);
        }
        add(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            value = (value ^ (c & 0xff)) * 0x100000001b3L;
            value = (value ^ (c >>> 8)) * 0x100000001b3L;
        }
        return this;
    }
}
