package dev.ember3d.nav;

import dev.ember3d.nav.internal.DetourMesh;

/** Meshes for tests of what is inside. */
public final class CrowdMeshes {

    private CrowdMeshes() {
    }

    /** {@link TestLevel}: ramps, steps and a bridge, in tiles of 16 m. */
    public static DetourMesh level() {
        return NavMeshBuilderTest.build(TestLevel.build(), 16f).detour();
    }
}
