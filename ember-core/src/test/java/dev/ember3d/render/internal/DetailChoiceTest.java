package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.render.DetailLevels;
import org.junit.jupiter.api.Test;

/** Passing from one level of detail to another (F3-159). */
class DetailChoiceTest {

    private static final float STEP = 0.05f;
    private final DetailFades fades = new DetailFades();
    private final DetailLevels d = new DetailLevels("model.middle", "model.far");

    private DetailFades.State frame(float share) {
        fades.beginFrame();
        DetailFades.State s = fades.choose(7, d, share, STEP);
        fades.endFrame();
        return s;
    }

    @Test
    void whatIsSeenForTheFirstTimeHasItsLevelAtOnce() {
        assertThat(frame(0.05f).changing()).isFalse();
        assertThat(d.level).isEqualTo(2);
    }

    @Test
    void aChangeTakesTheTimeOfBlend() {
        frame(0.5f);
        DetailFades.State s = frame(0.1f);
        assertThat(d.level).isEqualTo(1);
        assertThat(s.from).isZero();
        assertThat(s.share).isZero();
        assertThat(s.shown()).as("0 would stand for no change").isPositive();
        assertThat(frame(0.1f).share).isCloseTo(0.25f, within(1e-5f));
        for (int i = 0; i < 4; i++) {
            frame(0.1f);
        }
        assertThat(s.changing()).isFalse();
    }

    @Test
    void turningBackGoesOnFromWhereItIs() {
        frame(0.5f);
        frame(0.1f);
        frame(0.1f);
        DetailFades.State s = frame(0.5f);
        assertThat(d.level).isZero();
        assertThat(s.from).isEqualTo(1);
        assertThat(s.share).isCloseTo(0.75f, within(1e-5f));
    }

    @Test
    void withoutABlendItChangesAtOnce() {
        d.blend = 0f;
        frame(0.5f);
        assertThat(frame(0.1f).changing()).isFalse();
    }

    @Test
    void whatWasAwayForAFrameDoesNotBlend() {
        frame(0.5f);
        fades.beginFrame();
        fades.endFrame();
        assertThat(fades.get(7)).isNull();
        assertThat(frame(0.05f).changing()).isFalse();
    }

    @Test
    void hiddenThingsAreAskedAboutWhileATenthIsHidden() {
        assertThat(HiddenThings.worthIt(10, 100)).isTrue();
        assertThat(HiddenThings.worthIt(9, 100)).isFalse();
        assertThat(HiddenThings.worthIt(0, 0)).isFalse();
    }

    @Test
    void theSimplerModelTakesThePoseByTheNamesOfTheNodes() {
        ModelInstance whole = model("hand", "ring");
        whole.getNode("hand", true).localTransform.setToTranslation(1f, 2f, 3f);
        whole.getNode("hand", true).globalTransform.setToTranslation(1f, 2f, 3f);
        ModelInstance simple = model("hand", null);
        DetailPose.copy(whole, simple);
        simple.calculateTransforms();   // as the drawing does; it must not undo the pose
        assertThat(simple.getNode("hand", true).globalTransform.getTranslation(new Vector3()))
                .isEqualTo(new Vector3(1f, 2f, 3f));
    }

    private static ModelInstance model(String name, String child) {
        Node arm = new Node();
        arm.id = "arm";
        Node hand = new Node();
        hand.id = name;
        arm.addChild(hand);
        if (child != null) {
            Node more = new Node();
            more.id = child;
            hand.addChild(more);
        }
        Model model = new Model();
        model.nodes.add(arm);
        return new ModelInstance(model);
    }
}
