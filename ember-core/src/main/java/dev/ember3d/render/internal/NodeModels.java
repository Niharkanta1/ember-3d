package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;

/**
 * Model instances of one node of a model (F3-021, {@code Model.node}): the node's own meshes only, without its
 * children, with the node's transform reset so the entity's transform places it.
 */
final class NodeModels {

    private NodeModels() {
    }

    /** An instance of the node, or null when the model has no node with that name. */
    static ModelInstance instance(Model model, String node) {
        if (model.getNode(node, true) == null) {
            return null;
        }
        ModelInstance instance = new ModelInstance(model, node, true, false, false);
        Node copy = instance.nodes.first();
        while (copy.hasChildren()) {
            copy.removeChild(copy.getChild(0));
        }
        copy.translation.setZero();
        copy.rotation.idt();
        copy.scale.set(1f, 1f, 1f);
        instance.calculateTransforms();
        return instance;
    }
}
