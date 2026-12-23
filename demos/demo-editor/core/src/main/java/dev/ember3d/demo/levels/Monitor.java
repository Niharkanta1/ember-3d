package dev.ember3d.demo.levels;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;

/** A screen on a wall that shows another room (F3-123), at the map's objects for the screen, the camera and its aim. */
final class Monitor {

    private static final String TEXTURE = "texture.monitor";
    private static final float WIDTH = 2.4f;
    private static final float HEIGHT = 1.35f;

    private final RenderView view;

    Monitor(World world, RenderViews views, int screen, int camera, int looksAt) {
        Transform at = world.get(screen, Transform.class);
        PerspectiveCamera eye = new PerspectiveCamera();
        eye.fieldOfView = 62f;
        eye.near = 0.1f;
        eye.far = 60f;
        eye.position.set(world.get(camera, Transform.class).position);
        Vector3 aim = world.get(looksAt, Transform.class).position;
        eye.lookAt(aim.x, aim.y + 0.8f, aim.z);
        view = views.add(eye).setTexture(TEXTURE, 256, 144).setEvery(3);

        Quaternion turn = at.rotation;
        Vector3 corner = new Vector3(-WIDTH / 2f, 0.1f, 0.06f).mul(turn).add(at.position);
        Vector3 across = new Vector3(WIDTH, 0f, 0f).mul(turn);
        int picture = world.create();
        world.setName(picture, "monitor picture");
        Transform t = world.add(picture, new Transform());
        t.teleport(at.position);
        t.rotation.set(turn);
        Model model = world.add(picture, new Model("model.panel"));
        model.material = "material.monitor";
        world.add(picture, new MaterialParams().setTexture("screen", TEXTURE).set("corner", corner.x, corner.y,
                corner.z).set("across", across.x, across.y, across.z).set("height", HEIGHT));
    }

    /** Takes its view away; the renderer outlives the scene. */
    void remove() {
        view.remove();
    }
}
