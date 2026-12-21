package dev.ember3d.assets;

import com.badlogic.gdx.math.Matrix4;
import dev.ember3d.assets.internal.ModelNodes;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * One node of a loaded {@code "model"} asset (F3-099), also an empty one that level loading makes no entity of, such as
 * the end of a link.
 *
 * @param name its name in the file
 * @param parent its parent's place in the list, or -1
 * @param local its transform relative to its parent; not to be changed
 * @param mesh whether it has meshes of its own
 */
@PublicApi
public record ModelNode(String name, int parent, Matrix4 local, boolean mesh) {

    /**
     * Every node, parents before children. Allocates; for loading, not each frame.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model
     */
    public static List<ModelNode> read(Assets assets, String modelId) {
        List<ModelNode> out = new ArrayList<>();
        for (ModelNodes.NodeData node : ModelNodes.read(assets, modelId)) {
            out.add(new ModelNode(node.name, node.parent, node.local, node.mesh));
        }
        return out;
    }
}
