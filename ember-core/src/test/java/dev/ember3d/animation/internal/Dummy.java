package dev.ember3d.animation.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.ClipSet;
import net.mgsx.gltf.loaders.glb.GLBLoader;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** The KayKit dummy of demo-arena, loaded without a window: 41 joints, 76 clips. */
final class Dummy {

    private static SceneAsset asset;

    private Dummy() {
    }

    static Model model() {
        return asset().scene.model;
    }

    static SceneAsset asset() {
        if (asset == null) {
            HeadlessGdx.install();
            asset = new GLBLoader().load(Gdx.files.internal("../demos/demo-arena/core/assets/models/dummy.glb"));
            HeadlessGdx.clear();   // other tests start from nothing
        }
        return asset;
    }

    static Vector3[] positions(ModelInstance instance) {
        Array<Node> nodes = ClipSet.nodesOf(instance.nodes);
        Vector3[] out = new Vector3[nodes.size];
        for (int i = 0; i < out.length; i++) {
            out[i] = nodes.get(i).globalTransform.getTranslation(new Vector3());
        }
        return out;
    }

    /** The largest distance between two poses' nodes. */
    static float furthest(Vector3[] p, Vector3[] q) {
        float worst = 0f;
        for (int i = 0; i < p.length; i++) {
            worst = Math.max(worst, p[i].dst(q[i]));
        }
        return worst;
    }
}
