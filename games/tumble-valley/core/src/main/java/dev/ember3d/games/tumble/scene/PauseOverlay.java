package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The pause menu over the valley: the game's time stands while it is open and menus take the input. Resume, the
 * settings (F3-093), or quit to the title, which saves.
 */
final class PauseOverlay {

    private final EngineContext context;
    private final Ui ui;
    private final Runnable quit;
    private final Consumer<Runnable> settings;
    private Table panel;
    /** The settings are open over the paused game. */
    private boolean inSettings;

    /** @param settings opens the settings; their Back runs the given runnable */
    PauseOverlay(EngineContext context, Ui ui, Runnable quit, Consumer<Runnable> settings) {
        this.context = Objects.requireNonNull(context, "context");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.quit = Objects.requireNonNull(quit, "quit");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    boolean isOpen() {
        return panel != null || inSettings;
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
        menu.add("Settings", () -> {
            panel.remove();
            panel = null;
            inSettings = true;
            settings.accept(() -> {
                inSettings = false;
                context.input().popContext();
                context.time().setPaused(false);
                open();
            });
        });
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
        if (panel == null || inSettings) {
            return;
        }
        panel.remove();
        panel = null;
        context.input().popContext();
        context.time().setPaused(false);
    }
}
