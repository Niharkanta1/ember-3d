package dev.ember3d.demo.shaders;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import dev.ember3d.ui.Ui;

/**
 * Several cameras (F3-123), one after the other with key B: the whole window; split screen, with the demo's camera on
 * the left and one behind the walking pawn on the right, each with its own text; and a monitor on the island that
 * shows what a guard camera on its other side sees, once more in the corner of the UI.
 */
final class ViewShowcase {

    static final String[] LABELS = {"", "split screen", "monitor"};
    static final String TEXTURE = "texture.monitor";
    static final String MATERIAL = "material.monitor";
    static final int MONITOR_WIDTH = 256;
    static final int MONITOR_HEIGHT = 144;
    static final int MONITOR_EVERY = 2;

    private final PerspectiveCamera second = camera(60f);
    private final PerspectiveCamera guard = camera(70f);
    private final Rectangle area = new Rectangle();
    private final Label[] names = new Label[2];
    private RenderViews views;
    private RenderView added;
    private Model[] monitor;
    private Table corner;
    private float textScale;
    private int shown;

    private static PerspectiveCamera camera(float fieldOfView) {
        PerspectiveCamera camera = new PerspectiveCamera();
        camera.fieldOfView = fieldOfView;
        camera.near = 0.1f;
        camera.far = 200f;
        return camera;
    }

    void enter(EngineContext context, World world, Ui ui) {
        views = context.renderer().views();
        Model frame = box(world, "monitor-frame", null, 0f, 0.6f, 8.8f, 4.4f, 2.6f, 0.3f, null);
        MaterialParams screen = new MaterialParams().setTexture("screen", TEXTURE).set("corner", 2f, 0.8f, 0f)
                .set("across", -4f, 0f, 0f).set("height", 2.2f);
        Model picture = box(world, "monitor", MATERIAL, 0f, 0.8f, 8.6f, 4f, 2.2f, 0.1f, screen);
        monitor = new Model[] {frame, picture};
        guard.position.set(-6f, 4f, 3f);
        guard.lookAt(3f, 0f, -6f);

        for (int i = 0; i < names.length; i++) {
            names[i] = new Label("Player " + (i + 1), ui.skin());
            names[i].setTouchable(Touchable.disabled);
            ui.stage().addActor(names[i]);
        }
        textScale = names[0].getFontScaleX();
        corner = new Table();
        corner.setFillParent(true);
        corner.setTouchable(Touchable.disabled);
        ui.stage().addActor(corner);
        show(0);
    }

    private static Model box(World world, String name, String material, float x, float y, float z, float width,
            float height, float depth, MaterialParams params) {
        int entity = world.create();
        world.setName(entity, name);
        Transform t = new Transform();
        t.position.set(x, y, z);
        t.scale.set(width, height, depth);
        world.add(entity, t);
        Model model = new Model("model.crate");
        model.material = material;
        world.add(entity, model);
        if (params != null) {
            world.add(entity, params);
        }
        return model;
    }

    void next() {
        show((shown + 1) % LABELS.length);
    }

    String label() {
        return LABELS[shown];
    }

    private void show(int what) {
        exit();
        shown = what;
        if (what == 1) {
            views.main().setScreen(0f, 0f, 0.5f, 1f);
            added = views.add(second).setScreen(0.5f, 0f, 0.5f, 1f);
            added.postEffects().add("ember.vignette").set("strength", 0.6f);
        } else if (what == 2) {
            added = views.add(guard).setTexture(TEXTURE, MONITOR_WIDTH, MONITOR_HEIGHT).setEvery(MONITOR_EVERY);
            if (added.texture() != null) {
                corner.top().right().add(new Image(added.texture())).size(MONITOR_WIDTH, MONITOR_HEIGHT).pad(12f);
            }
        }
        for (Model m : monitor) {
            m.visible = what == 2;
        }
        for (Label name : names) {
            name.setVisible(what == 1);
        }
    }

    /** Takes its view away; the renderer outlives the scene. */
    void exit() {
        if (added != null) {
            added.remove();
            added = null;
        }
        corner.clearChildren();
        views.main().setScreen(0f, 0f, 1f, 1f);
    }

    /** The second player's camera behind the pawn, and each player's text in their part of the window. */
    void update(Transform walker, Ui ui, int screenWidth, int screenHeight) {
        if (shown != 1) {
            return;
        }
        second.position.set(0f, 2.6f, -4.5f).mul(walker.rotation).add(walker.position);
        second.up.set(0f, 1f, 0f);
        second.lookAt(walker.position.x, 1.2f, walker.position.z);
        float unitX = ui.width() / screenWidth;
        float unitY = ui.height() / screenHeight;
        for (int i = 0; i < names.length; i++) {
            views.get(i).getArea(area);
            // As big in its part as it would be in the whole window, but never hard to read.
            float scale = Math.max(0.6f, Math.min(area.width / screenWidth, area.height / screenHeight));
            names[i].setFontScale(textScale * scale * 2f);
            names[i].pack();
            names[i].setPosition((area.x + area.width / 2f) * unitX, (area.y + area.height) * unitY - 12f,
                    Align.top | Align.center);
        }
    }
}
