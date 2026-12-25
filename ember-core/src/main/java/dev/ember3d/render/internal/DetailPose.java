package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;

/** Gives the simpler model of an animated one its pose (F3-159): that of each node of the same name. */
final class DetailPose {

    private DetailPose() {
    }

    static void copy(ModelInstance from, ModelInstance to) {
        for (int i = 0; i < to.nodes.size; i++) {
            copy(from, to.nodes.get(i));
        }
        for (int i = 0; i < to.nodes.size; i++) {
            to.nodes.get(i).calculateBoneTransforms(true);
        }
    }

    private static void copy(ModelInstance from, Node to) {
        Node source = from.getNode(to.id, true);
        if (source != null) {
            to.isAnimated = true;   // calculateTransforms keeps the pose then
            to.localTransform.set(source.localTransform);
            to.globalTransform.set(source.globalTransform);
        } else if (to.hasParent()) {
            to.globalTransform.set(to.getParent().globalTransform).mul(to.localTransform);
        }
        for (Node child : to.getChildren()) {
            copy(from, child);
        }
    }
}
