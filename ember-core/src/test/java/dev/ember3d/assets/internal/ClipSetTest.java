package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodeKeyframe;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import java.lang.ref.WeakReference;
import org.junit.jupiter.api.Test;

/** A model's clips in flat arrays, shared by its characters (F3-067, criterion 6). */
class ClipSetTest {

    private static Model model(float... times) {
        Model model = new Model();
        Node hip = node("hip");
        Node foot = node("foot");
        hip.addChild(foot);
        foot.translation.set(0f, -1f, 0f);
        model.nodes.add(hip);
        model.animations.add(clip("good", foot, 0f, 0.5f, 1f));
        if (times != null) {
            model.animations.add(clip("odd", foot, times));
        }
        return model;
    }

    private static Node node(String id) {
        Node n = new Node();
        n.id = id;
        return n;
    }

    private static Animation clip(String id, Node node, float... times) {
        Animation a = new Animation();
        a.id = id;
        a.duration = 1f;
        NodeAnimation na = new NodeAnimation();
        na.node = node;
        na.translation = new Array<>();
        na.scaling = new Array<>();
        for (float t : times) {
            na.translation.add(new NodeKeyframe<>(t, new Vector3(t, 0f, 0f)));
            na.scaling.add(new NodeKeyframe<>(t, new Vector3(1f, 1f, 1f)));
        }
        a.nodeAnimations.add(na);
        return a;
    }

    @Test
    void itIsMadeOncePerModelAndGoesWithIt() {
        Model model = model((float[]) null);
        ClipSet set = ClipSet.of(model);
        assertThat(ClipSet.of(model)).isSameAs(set);
        assertThat(ClipSet.of(model((float[]) null))).isNotSameAs(set);
        assertThat(set.posable()).isTrue();
        assertThat(ClipSet.of(new Model()).posable()).isFalse();

        WeakReference<ClipSet> kept = new WeakReference<>(set);
        set = null;
        model = null;
        for (int i = 0; i < 50 && kept.get() != null; i++) {
            System.gc();
        }
        assertThat(kept.get()).as("nothing but the model keeps it").isNull();
    }

    @Test
    void nodesComeParentsFirstAndStillChannelsAreLeftOut() {
        ClipSet set = ClipSet.of(model((float[]) null));
        assertThat(set.nodes).isEqualTo(2);
        assertThat(set.node("foot")).isEqualTo(1);
        assertThat(set.parent).containsExactly(-1, 0);
        assertThat(set.node("nose")).isEqualTo(-1);
        ClipSet.Clip clip = set.clip("good");
        assertThat(clip.duration).isEqualTo(1f);
        assertThat(clip.scales).as("the scale stays as at rest").isEmpty();
        assertThat(clip.translations).hasSize(1);
        assertThat(clip.translations[0].keys[3]).isCloseTo(0.5f, within(0f));
    }

    @Test
    void aClipWithoutKeysOrWithTimesOutOfOrderIsRefused() {
        assertThat(ClipSet.of(model()).clipNames()).containsExactly("good");
        assertThat(ClipSet.of(model(0f, 0.8f, 0.3f)).clipNames()).containsExactly("good");
        assertThat(ClipSet.of(model(0f, 0.3f, 0.3f)).clipNames()).containsExactly("good", "odd");
    }
}
