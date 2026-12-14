package dev.ember3d.demo.world;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.ui.MenuList;

/**
 * The title (F3-043): Continue (when the slot loads, with its seed and rooms visited), New world (a random seed, or
 * the dev launcher's {@code --seed}), Quit.
 */
final class TitleScene extends Scene {

    private final Long seed;
    private final String notice;
    private final boolean resume;

    TitleScene(Long seed) {
        this(seed, null, false);
    }

    /**
     * With a line to show above the menu, such as why a save could not be resumed; {@code resume} takes Continue at
     * once when there is a slot (the dev launcher's {@code --continue}).
     */
    TitleScene(Long seed, String notice, boolean resume) {
        this.seed = seed;
        this.notice = notice;
        this.resume = resume;
    }

    @Override
    protected void enter(EngineContext context) {
        WorldSave.Slot slot = WorldSave.read(context.saves());
        if (resume && slot != null) {
            context.scenes().replace(new WorldScene(WorldScene.Start.resume(slot.data()), 0));
            return;
        }
        Table panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.pad(ui().dp(16f));
        panel.add(new Label("Ember3D World", ui().skin(), "title")).padBottom(ui().dp(4f)).row();
        Label sub = new Label("A world generated from a seed, kept between sessions", ui().skin());
        sub.setAlignment(Align.center);
        panel.add(sub).padBottom(ui().dp(12f)).row();
        if (notice != null) {
            panel.add(new Label(notice, ui().skin())).padBottom(ui().dp(8f)).row();
        }
        MenuList menu = new MenuList(ui());
        if (slot != null) {
            menu.add("Continue  (" + slot.summary() + ")",
                    () -> context.scenes().replace(new WorldScene(WorldScene.Start.resume(slot.data()), 0)));
        }
        menu.add(seed != null ? "New world (seed " + seed + ")" : "New world",
                () -> context.scenes().replace(new WorldScene(WorldScene.Start.fresh(seed), 0)));
        menu.add("Quit", () -> Gdx.app.exit());
        menu.onBack(() -> Gdx.app.exit());
        menu.focus(0);
        panel.add(menu).minWidth(ui().dp(220f));
        ui().root().add(panel);
    }
}
