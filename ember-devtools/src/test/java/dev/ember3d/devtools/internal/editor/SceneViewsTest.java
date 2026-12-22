package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.RenderLook;
import org.junit.jupiter.api.Test;

/** The parts of the scene and the selected camera's place (F3-123). Drawing them is in the scripted checks. */
class SceneViewsTest {

    private final FlyCamera fly = new FlyCamera();
    private final SceneViews views = new SceneViews(new ViewArea() {
        @Override
        public float width() {
            return 800f;
        }

        @Override
        public float height() {
            return 600f;
        }
    }, fly);

    @Test
    void newPartsLookAtTheSamePlaceFromOtherSides() {
        Vector3 middle = fly.focus(new Vector3());
        views.show(4);
        SceneViews.Kept kept = views.keep();
        assertThat(kept.flies()).extracting(SceneViews::name).containsExactly("Perspective", "Top", "Front", "Right");
        for (FlyCamera each : kept.flies()) {
            assertThat(each.focus(new Vector3()).dst(middle)).isLessThan(0.01f);
        }
        assertThat(views.area.width()).isEqualTo(400f);
        assertThat(views.area.height()).isEqualTo(300f);
    }

    @Test
    void thePartThatIsWorkedInStaysWhenOthersGo() {
        views.show(4);
        views.followHeld(500f, 400f, 0f);   // the lower right one
        assertThat(views.active()).isEqualTo(3);
        assertThat(SceneViews.name(fly)).isEqualTo("Right");
        views.setLook(RenderLook.WIRE);
        views.show(1);
        assertThat(views.active()).isZero();
        assertThat(SceneViews.name(fly)).isEqualTo("Right");
        assertThat(views.look()).isEqualTo(RenderLook.WIRE);
        assertThat(views.area.width()).isEqualTo(800f);
    }

    @Test
    void aPartKeepsItsCameraAndTheGamesFieldOfView() {
        views.show(2);
        Vector3 first = new Vector3(fly.position);
        assertThat(views.followHeld(600f, 10f, 35f)).as("the second part has its own").isZero();
        fly.fly(5f, 0f, 0f);
        assertThat(views.followHeld(10f, 10f, 0f)).isEqualTo(35f);
        assertThat(fly.position).isEqualTo(first);
    }

    @Test
    void whatIsKeptComesBackWithItsParts() {
        views.show(4);
        views.followHeld(500f, 10f, 0f);
        views.setLook(RenderLook.UNLIT);
        FlyCamera other = new FlyCamera();
        SceneViews next = new SceneViews(new ViewArea(), other);
        next.restoreAll(views.keep());
        assertThat(next.count()).isEqualTo(4);
        assertThat(next.active()).isEqualTo(1);
        assertThat(next.look()).isEqualTo(RenderLook.UNLIT);
        assertThat(SceneViews.name(other)).isEqualTo("Top");
    }

    @Test
    void aRigsPictureIsWhereItsSystemWouldPutTheCamera() {
        World world = new World(false);
        int rig = world.create();
        Transform at = new Transform();
        at.position.set(1f, 0f, 2f);
        world.add(rig, at);
        assertThat(CameraPicture.shows(world, rig)).isFalse();
        OrbitCamera orbit = new OrbitCamera();
        orbit.pitch = 0f;
        orbit.distance = 10f;
        world.add(rig, orbit);
        assertThat(CameraPicture.shows(world, rig)).isTrue();

        PerspectiveCamera camera = new PerspectiveCamera();
        new CameraPicture().place(world, rig, null, camera, new Vector3(0f, 0f, 1f), 60f);
        assertThat(camera.position.dst(1f, 0f, -8f)).as("yaw 0 looks along +Z: %s", camera.position)
                .isLessThan(0.01f);
        assertThat(camera.fieldOfView).isEqualTo(orbit.fieldOfView);

        world.remove(rig, OrbitCamera.class);
        SideCamera side = new SideCamera();
        side.pitch = 0f;
        side.distance = 10f;
        side.height = 1f;
        world.add(rig, side);
        new CameraPicture().place(world, rig, null, camera, new Vector3(0f, 0f, 1f), 60f);
        assertThat(camera.position.dst(1f, 1f, 12f)).as("across the axis: %s", camera.position).isLessThan(0.01f);
        assertThat(camera.up.y).isCloseTo(1f, within(1e-4f));
        assertThat(world.has(rig, FollowCamera.class)).isFalse();
    }
}
