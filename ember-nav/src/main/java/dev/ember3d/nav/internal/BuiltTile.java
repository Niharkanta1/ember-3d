package dev.ember3d.nav.internal;

import org.recast4j.detour.MeshData;

/** One tile, or a whole solo mesh, as the library built it. A mesh takes it over: used once. */
public final class BuiltTile {

    final MeshData data;

    BuiltTile(MeshData data) {
        this.data = data;
    }
}
