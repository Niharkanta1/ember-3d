package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import dev.ember3d.render.Renderer;
import java.lang.reflect.Proxy;

/** A weapon with a sight before a camera, without a window (F3-163). */
final class HeldWeapon {

    static final float NEAR_VIEW = 50f;

    final CameraHarness h = new CameraHarness();
    final ViewModel m = new ViewModel();
    final ViewSight sight = new ViewSight();
    final int gun = h.target(0f, 0f, 0f);
    final ViewModelSystem models;
    final ViewSightSystem sights;
    /** The scope's camera, once there is one. */
    PerspectiveCamera scope;
    boolean scopeDrawn = true;

    HeldWeapon() {
        RenderView view = proxy(RenderView.class, (name, args) -> {
            if (name.equals("setEnabled")) {
                scopeDrawn = (Boolean) args[0];
            }
            return name.equals("isEnabled") ? scopeDrawn : null;
        });
        RenderViews views = proxy(RenderViews.class, (name, args) -> {
            scope = (PerspectiveCamera) args[0];
            scope.viewportWidth = 512f;
            scope.viewportHeight = 512f;
            return view;
        });
        Renderer renderer = proxy(Renderer.class, (name, args) -> switch (name) {
            case "camera" -> h.camera;
            case "nearLayer" -> 1;
            case "nearFieldOfView" -> NEAR_VIEW;
            case "views" -> views;
            default -> throw new AssertionError(name);
        });
        models = new ViewModelSystem(h.world, renderer);
        sights = new ViewSightSystem(h.world, renderer, models);
        h.world.addSystem(models);
        h.world.addSystem(sights);
        h.world.add(gun, m);
        h.world.add(gun, sight);
        look(0f, 0f);
    }

    private interface Answer {
        Object of(String name, Object[] args);
    }

    private static <T> T proxy(Class<T> type, Answer answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (self, method, args) -> answer.of(method.getName(), args)));
    }

    void look(float yaw, float pitch) {
        CameraPose.direction(yaw, -pitch, h.camera.direction);
        h.camera.up.set(0f, 1f, 0f);
        h.camera.update();
    }

    /** A point of the weapon in the world. */
    Vector3 point(Vector3 own) {
        return new Vector3(own).mul(h.world.transforms().getWorldMatrix(gun, new Matrix4()));
    }

    /** Where the near layer shows a place, in pixels of the main view. */
    Vector3 near(Vector3 place) {
        PerspectiveCamera near = new PerspectiveCamera(NEAR_VIEW, h.camera.viewportWidth, h.camera.viewportHeight);
        near.near = 0.01f;
        near.position.set(h.camera.position);
        near.direction.set(h.camera.direction);
        near.up.set(h.camera.up);
        near.update();
        return near.project(new Vector3(place), 0f, 0f, near.viewportWidth, near.viewportHeight);
    }

    Vector3 main(Vector3 place) {
        return h.camera.project(new Vector3(place), 0f, 0f, h.camera.viewportWidth, h.camera.viewportHeight);
    }
}
