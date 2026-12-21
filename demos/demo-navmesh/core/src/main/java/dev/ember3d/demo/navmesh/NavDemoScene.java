package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.ui.Ui;
import java.util.List;

/**
 * What the demo's three scenes share (F3-101): light, a camera from above, a caption with buttons, pause and the way
 * back to the title, what the debug overlay draws, and a budget run's frame around the scene's own.
 */
abstract class NavDemoScene extends Scene {

    private static final float CAPTION_EVERY = 0.25f;

    final NavMeshDemo.Options options;
    /** The scripted run, or null while someone plays. */
    final NavDemoRun run;
    final NavBudgetMeter meter;
    TopDownCamera rig;
    /** Which of its views the debug overlay draws. */
    int view;
    private Label caption;
    private Table buttons;
    private float captionIn;
    private float runLeft;

    NavDemoScene(NavMeshDemo.Options options) {
        this.options = options;
        run = options.run;
        meter = new NavBudgetMeter(options.collector);
    }

    // ---- What a scene does -----------------------------------------------------------------------------------------

    /** Makes the scene; returns the entity the camera follows. */
    abstract int build(EngineContext context);

    /** One frame while someone plays. */
    abstract void play(float delta);

    /** One frame of a run, {@code seconds} from its start; returns whether all tiles that should be there are. */
    abstract boolean pilot(float seconds, float delta);

    /** The names of the overlay's views, the first shown at the start. */
    abstract String[] views();

    /** Draws the view for this frame; the overlay is visible. */
    abstract void drawView(int view);

    abstract String status();

    /** What the run came to, for its lines. */
    abstract String outcome();

    abstract int agents();

    /** Whether the crowd's step has walkers in it. */
    abstract boolean walkers();

    // ----------------------------------------------------------------------------------------------------------------

    @Override
    protected final void enter(EngineContext context) {
        context.time().setPaused(false);
        context.renderer().environment().show(null);
        context.renderer().lighting().ambientIntensity = 0.4f;
        int sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(25f, 60f, 20f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 1.6f;

        int followed = build(context);
        int camera = world().create();
        rig = world().add(camera, new TopDownCamera());
        rig.target = world().ref(followed);
        rig.distance = 24f;
        rig.pitch = 56f;
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
        addCaption();
        context.renderer().materials().warmUp(world());
        if (run != null) {
            runLeft = run.seconds();
            meter.start();
            NavBudgetMeter.LOG.info("Run " + run.title() + " for " + run.seconds() + " s");
        }
    }

    private void addCaption() {
        caption = new Label(run == null ? "" : "Measuring: " + run.title(), ui().skin());
        caption.setAlignment(Align.center);
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(4f), ui().dp(10f), ui().dp(4f), ui().dp(10f));
        panel.setTouchable(Touchable.disabled);
        buttons = new Table();
        ui().root().bottom().add(panel).padBottom(ui().dp(6f)).row();
        ui().root().add(buttons).padBottom(ui().dp(8f));
        if (run == null) {
            addButtons();
            addButton("View", this::nextView);
            addButton("Title", this::toTitle);
        }
    }

    /** The scene's own buttons. */
    abstract void addButtons();

    final void addButton(String text, Runnable action) {
        buttons.add(button(ui(), text, action)).pad(0f, ui().dp(5f), 0f, ui().dp(5f));
    }

    static TextButton button(Ui ui, String text, Runnable action) {
        TextButton button = new TextButton(text, ui.skin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    private void nextView() {
        view = (view + 1) % views().length;
        captionIn = 0f;
    }

    private void toTitle() {
        context().scenes().replace(new TitleScene(options));
    }

    @Override
    protected final void update(float delta) {
        EngineContext context = context();
        if (run != null) {
            if (runLeft > 0f) {
                measure(delta);
            }
            return;
        }
        if (context.input().justPressed("title")) {
            toTitle();
            return;
        }
        if (context.input().justPressed("pause")) {
            context.time().setPaused(!context.time().paused());
            captionIn = 0f;
        }
        if (context.input().justPressed("view")) {
            nextView();
        }
        if (!context.time().paused()) {
            play(delta);
        }
        if (context.debug().isVisible()) {
            drawView(view);
        }
        captionIn -= context.time().unscaledDelta();
        if (captionIn <= 0f) {
            captionIn = CAPTION_EVERY;
            caption.setText(context.time().paused() ? "Paused - P to go on" : status()
                    + (context.debug().isVisible() ? "   |   view: " + views()[view] : ""));
        }
    }

    private void measure(float delta) {
        boolean complete = pilot(run.seconds() - runLeft, delta);
        meter.frame(Gdx.graphics.getDeltaTime(), complete);
        runLeft -= Gdx.graphics.getDeltaTime();
        if (runLeft > 0f) {
            return;
        }
        List<String> lines = meter.report(run, outcome(), agents(), walkers());
        for (String line : lines) {
            NavBudgetMeter.LOG.info(line);
        }
        caption.setText(lines.get(lines.size() - 1));
        if (run.keep() != null) {
            try {
                run.keep().accept(lines);
            } catch (RuntimeException e) {
                NavBudgetMeter.LOG.warn("Could not keep the run's lines: " + e.getMessage());
            }
        }
        if (run.exit()) {
            Gdx.app.exit();
        }
    }
}
