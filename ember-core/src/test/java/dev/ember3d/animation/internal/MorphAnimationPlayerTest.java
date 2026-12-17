package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodeKeyframe;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.utils.Array;
import net.mgsx.gltf.loaders.shared.animation.Interpolation;
import net.mgsx.gltf.scene3d.animation.AnimationControllerHack;
import net.mgsx.gltf.scene3d.animation.NodeAnimationHack;
import net.mgsx.gltf.scene3d.model.ModelInstanceHack;
import net.mgsx.gltf.scene3d.model.NodePlus;
import net.mgsx.gltf.scene3d.model.WeightVector;

/** The same checks on a model whose clips move a morph target: gdx-gltf's controllers play it (F3-067, criterion 9). */
class MorphAnimationPlayerTest extends AnimationPlayerTest {

    @Override
    boolean posed() {
        return false;
    }

    @Override
    Node node() {
        NodePlus node = new NodePlus();
        node.weights = new WeightVector(1);
        return node;
    }

    @Override
    NodeAnimation nodeAnimation() {
        NodeAnimationHack na = new NodeAnimationHack();
        na.translationMode = Interpolation.LINEAR;
        na.weightsMode = Interpolation.LINEAR;
        na.weights = new Array<>();
        na.weights.add(new NodeKeyframe<>(0f, new WeightVector(1)));
        return na;
    }

    @Override
    ModelInstance instance(Model model) {
        ModelInstance instance = new ModelInstanceHack(model);
        assertThat(instance.animations.size).isEqualTo(2);
        return instance;
    }

    @Override
    AnimationController controller(ModelInstance instance) {
        return new AnimationControllerHack(instance);
    }
}
