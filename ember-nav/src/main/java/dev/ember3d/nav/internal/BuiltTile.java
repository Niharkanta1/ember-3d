package dev.ember3d.nav.internal;

import org.recast4j.detour.MeshData;

/** One tile, or a whole solo mesh, as the library built it. A mesh takes it over: used once. */
public final class BuiltTile {

    final MeshData data;
    /** Found links that were too many. */
    final int linksLeftOut;

    BuiltTile(MeshData data) {
        this(data, 0);
    }

    BuiltTile(MeshData data, int linksLeftOut) {
        this.data = data;
        this.linksLeftOut = linksLeftOut;
    }
}
