package dev.ember3d.assets.internal;

import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** A model made while running, not read from a file. */
interface Made {

    SceneAsset asset();

    void dispose();
}
