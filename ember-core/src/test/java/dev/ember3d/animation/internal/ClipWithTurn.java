package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodeKeyframe;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.assets.internal.ClipSet;

/** One bone that goes 1 m forward and up in a second and turns by 90 degrees. */
final class ClipWithTurn {

    final ClipSet set;
    final ClipSet.Clip clip;

    ClipWithTurn() {
        Model model = new Model();
        Node bone = new Node();
        bone.id = "bone";
        model.nodes.add(bone);
        Animation a = new Animation();
        a.id = "Turn";
        a.duration = 1f;
        NodeAnimation n = new NodeAnimation();
        n.node = bone;
        n.translation = new Array<>();
        n.translation.add(new NodeKeyframe<>(0f, new Vector3()));
        n.translation.add(new NodeKeyframe<>(1f, new Vector3(0f, 1f, 1f)));
        n.rotation = new Array<>();
        n.rotation.add(new NodeKeyframe<>(0f, new Quaternion()));
        n.rotation.add(new NodeKeyframe<>(1f, new Quaternion(Vector3.Y, 90f)));
        a.nodeAnimations.add(n);
        model.animations.add(a);
        set = ClipSet.of(model);
        clip = set.clip("Turn");
    }
}
