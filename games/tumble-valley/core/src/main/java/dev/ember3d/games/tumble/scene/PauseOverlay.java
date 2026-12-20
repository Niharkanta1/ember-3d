package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.Objects;

/**
 * The pause menu over the valley: the game's time stands while it is open and menus take the input. Resume or quit to
 * the title; settings and saving come with F3-093.
 */
final class PauseOverlay {

    private final EngineContext context;
    private final Ui ui;
    private final Runnable quit;
    private Table panel;

    PauseOverlay(EngineContext context, Ui ui, Runnable quit) {
        this.context = Objects.requireNonNull(context, "context");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.quit = Objects.requireNonNull(quit, "quit");
    }

    boolean isOpen() {
        return panel != null;
    }

    void open() {
        if (panel != null) {
            return;
        }
        context.time().setPaused(true);
        context.input().pushContext(TitleScene.MENU_INPUT);
        panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(ui.dp(16f));
        panel.add(new Label("Paused", ui.skin(), "title")).padBottom(ui.dp(12f)).row();
        MenuList menu = new MenuList(ui);
        menu.add("Resume", this::close);
        menu.add("Quit to title", () -> {
            close();
            quit.run();
        });
        menu.onBack(this::close);
        panel.add(menu);
        Table full = new Table();
        full.setFillParent(true);
        full.setBackground(ui.skin().newDrawable("white", 0f, 0f, 0f, 0.45f));
        full.add(panel);
        ui.stage().addActor(full);
        panel = full;
        menu.focus(0);
    }

    void close() {
        if (panel == null) {
            return;
        }
        panel.remove();
        panel = null;
        context.input().popContext();
        context.time().setPaused(false);
    }
}
