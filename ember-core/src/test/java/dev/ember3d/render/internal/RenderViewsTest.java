package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Several cameras (F3-123): their places, order, limits and rays. What they draw is in demo-shaders' runPictures. */
class RenderViewsTest {

    private GdxRenderer renderer;
    private RenderViews views;
    private float width;
    private float height;

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        width = EngineViews.windowWidth();
        height = EngineViews.windowHeight();
        renderer = new GdxRenderer(QualityTier.LOW_POLY, new Color(Color.BLACK), HeadlessGdx.stub(Batch.class));
        renderer.resize(801, 600);
        views = renderer.views();
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
    }

    private static PerspectiveCamera camera() {
        PerspectiveCamera camera = new PerspectiveCamera(60f, 1f, 1f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.direction.set(0f, 0f, 1f);
        return camera;
    }

    @Test
    void theMainViewIsTheRenderersCameraInTheWholeWindow() {
        assertThat(views.size()).isEqualTo(1);
        assertThat(views.main()).isSameAs(views.get(0));
        assertThat(views.main().camera()).isSameAs(renderer.camera());
        assertThat(views.main().postEffects()).isSameAs(renderer.postEffects());
        assertThat(views.main().getArea(new Rectangle())).isEqualTo(new Rectangle(0f, 0f, 801f, 600f));
        assertThatThrownBy(() -> views.main().remove()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> views.main().setTexture("t", 8, 8)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> views.main().setShadows(false)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void neighboursShareAnEdgeAndFollowTheWindow() {
        views.main().setScreen(0f, 0f, 0.5f, 1f);
        RenderView right = views.add(camera()).setScreen(0.5f, 0f, 0.5f, 1f);
        Rectangle a = views.main().getArea(new Rectangle());
        Rectangle b = right.getArea(new Rectangle());
        assertThat(a.x + a.width).isEqualTo(b.x);
        assertThat(b.x + b.width).isEqualTo(801f);

        renderer.resize(400, 300);
        assertThat(right.getArea(b)).isEqualTo(new Rectangle(200f, 0f, 200f, 300f));
        ((EngineViews) views).beginFrame();
        assertThat(right.camera().viewportWidth / right.camera().viewportHeight).isCloseTo(2f / 3f, within(1e-6f));
        assertThat(renderer.camera().viewportWidth).isEqualTo(200f);
        assertThat(views.at(width * 0.25f, 1f)).isSameAs(views.main());
        assertThat(views.at(width * 0.75f, 1f)).isSameAs(right);
        right.setEnabled(false);
        assertThat(views.at(width * 0.75f, 1f)).as("nothing is drawn there").isNull();
    }

    @Test
    void viewsAreDrawnInTheirOrderAndTheirNumberIsLimited() {
        RenderView first = views.add(camera());
        while (views.size() < RenderViews.MAX) {
            views.add(camera());
        }
        assertThatThrownBy(() -> views.add(camera())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("remove one first");
        assertThat(views.get(1)).isSameAs(first);
        first.remove();
        first.remove();   // twice does no harm
        assertThat(views.size()).isEqualTo(RenderViews.MAX - 1);
        assertThatThrownBy(() -> first.setScreen(0f, 0f, 1f, 1f)).hasMessageContaining("removed");
        views.main().setScreen(0f, 0f, 0.5f, 0.5f).setLayers(2).setLook(RenderLook.UNLIT);
        views.clear();
        assertThat(views.size()).isEqualTo(1);
        assertThat(views.main().getArea(new Rectangle())).isEqualTo(new Rectangle(0f, 0f, 801f, 600f));
        assertThat(views.main().layers()).isEqualTo(~0);
        assertThat(views.main().look()).isEqualTo(RenderLook.LIT);
    }

    @Test
    void wrongPlacesAndTexturesSaySo() {
        RenderView view = views.add(camera());
        assertThatThrownBy(() -> view.setScreen(0.6f, 0f, 0.5f, 1f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> view.setScreen(0f, 0f, 0f, 1f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> view.setScreen(Float.NaN, 0f, 1f, 1f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> view.setTexture("t", 0, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> view.setEvery(2)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("setTexture");
        view.setTexture("texture.monitor", 64, 32).setEvery(2);
        view.setTexture("texture.monitor", 128, 64);   // its own again, in another size
        assertThat(view.textureId()).isEqualTo("texture.monitor");
        assertThat(view.getArea(new Rectangle())).isEqualTo(new Rectangle(0f, 0f, 128f, 64f));
        RenderView other = views.add(camera());
        assertThatThrownBy(() -> other.setTexture("texture.monitor", 64, 32))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("another view's");
        view.remove();
        other.setTexture("texture.monitor", 64, 32);
    }

    @Test
    void aTextureIsDrawnEveryNthFrameAndTheMainViewLeadsUnlessItIsOff() {
        EngineViews all = (EngineViews) views;
        EngineView slow = (EngineView) views.add(camera()).setTexture("a", 8, 8).setEvery(3);
        int due = 0;
        for (int i = 0; i < 9; i++) {
            all.beginFrame();
            if (slow.due) {
                due++;
                slow.drawn = true;
            }
        }
        assertThat(due).as("at once, then every third").isBetween(3, 4);
        assertThat(all.lead()).isSameAs(views.main());
        views.main().setEnabled(false);
        assertThat(all.lead()).as("nothing on the screen").isSameAs(views.main());
        RenderView screen = views.add(camera());
        assertThat(all.lead()).isSameAs(screen);
    }

    @Test
    void theRayGoesThroughThePointOfTheView() {
        views.main().setScreen(0f, 0f, 0.5f, 1f);
        PerspectiveCamera camera = camera();
        camera.position.set(3f, 2f, 1f);
        RenderView right = views.add(camera).setScreen(0.5f, 0.5f, 0.5f, 0.5f);
        RenderView texture = views.add(camera()).setTexture("a", 200, 100);
        ((EngineViews) views).beginFrame();
        Ray ray = renderer.picking().ray(right, width * 0.75f, height * 0.25f, new Ray());
        assertThat(ray.direction.epsilonEquals(new Vector3(0f, 0f, 1f), 1e-3f)).as("%s", ray).isTrue();
        assertThat(ray.origin.x).isCloseTo(3f, within(1e-3f));
        right.ray(width * 0.75f, 0f, ray);
        assertThat(ray.direction.y).as("the upper edge").isCloseTo(0.5f, within(1e-3f));
        texture.ray(100f, 50f, ray);
        assertThat(ray.direction.epsilonEquals(new Vector3(0f, 0f, 1f), 1e-3f)).isTrue();
        texture.setFlatView(10f);
        ((EngineViews) views).beginFrame();
        texture.ray(100f, 0f, ray);
        assertThat(ray.direction.epsilonEquals(new Vector3(0f, 0f, 1f), 1e-3f)).as("no perspective").isTrue();
        assertThat(ray.origin.y).isCloseTo(5f, within(1e-2f));
    }

    @Test
    void aViewKnowsItsLayersAndTheMaterialsThatShowItsTexture() {
        PassView view = new PassView();
        assertThat(view.showsLayer(0) && view.showsLayer(31)).isTrue();
        view.layers = 1 << 3;
        assertThat(view.showsLayer(3)).isTrue();
        assertThat(view.showsLayer(0)).isFalse();
        ParamTable params = RenderAccess.hooks().table(new MaterialParams().set("size", 2f).setTexture("screen", "a"));
        assertThat(params.hasTexture("a")).isTrue();
        assertThat(params.hasTexture("b")).isFalse();
    }

    @Test
    void aViewCanShareTheMainViewsEffects() {
        RenderView view = views.add(camera());
        views.main().postEffects().add("ember.vignette");
        PostChain chain = (PostChain) view.postEffects();
        assertThat(chain.plan()).isZero();
        view.sharePostEffects(true);
        assertThat(chain.plan()).isEqualTo(1);
        assertThat(chain.planned().first()).as("with its values").isSameAs(views.main().postEffects().get(0));
        assertThat(view.postEffects().size()).as("its own list stays").isZero();
        view.sharePostEffects(false);
        assertThat(chain.plan()).isZero();
        assertThatThrownBy(() -> views.main().sharePostEffects(true)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void withoutShadowsEveryPointIsInFrontOfTheMap() {
        for (Vector3 at : new Vector3[] {new Vector3(), new Vector3(100f, -20f, 40f), new Vector3(-7f, 3f, 900f)}) {
            Vector3 uv = at.prj(SunShadow.LIT).scl(0.5f).add(0.5f);   // as shadows.glsl does
            assertThat(uv.x).isEqualTo(0.5f);
            assertThat(uv.y).isEqualTo(0.5f);
            assertThat(uv.z).isEqualTo(-1f);
        }
    }

    @Test
    void framesAndRaysAllocateNothing() {
        views.main().setScreen(0f, 0f, 0.5f, 1f);
        RenderView right = views.add(camera()).setScreen(0.5f, 0f, 0.5f, 1f);
        EngineViews all = (EngineViews) views;
        Ray ray = new Ray();
        Rectangle area = new Rectangle();
        com.sun.management.ThreadMXBean memory =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long bytes = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long before = memory.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 2000; i++) {
                all.beginFrame();
                all.lead();
                right.getArea(area);
                ((EngineView) right).place();
            }
            bytes = Math.min(bytes, memory.getCurrentThreadAllocatedBytes() - before);
        }
        assertThat(bytes).isLessThan(2000);
        assertThat(right.ray(1f, 1f, ray)).isSameAs(ray);
    }
}
