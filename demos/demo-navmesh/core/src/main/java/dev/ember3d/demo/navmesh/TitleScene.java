package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;

/** The demo's start (F3-101): three scenes to choose from. */
final class TitleScene extends Scene {

    private static final String[] WHAT = {
        "Tower - send workers about, open doors, push crates; guards patrol a baked level",
        "Crowd - up to 64 agents through one doorway",
        "Ground - grid hunters against navmesh hunters on generated ground",
    };

    private final NavMeshDemo.Options options;

    TitleScene(NavMeshDemo.Options options) {
        this.options = options;
    }

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);
        ui().root().center();
        ui().root().add(new Label("Ember3D navmeshes", ui().skin())).padBottom(ui().dp(18f)).row();
        for (NavDemoRun.Kind kind : NavDemoRun.Kind.values()) {
            TextButton button = NavDemoScene.button(ui(), WHAT[kind.ordinal()],
                    () -> context.scenes().replace(NavMeshDemo.scene(kind, options)));
            ui().root().add(button).fillX().padBottom(ui().dp(12f)).row();
        }
    }
}
