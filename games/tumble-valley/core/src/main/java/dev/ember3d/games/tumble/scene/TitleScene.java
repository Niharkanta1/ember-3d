package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.games.tumble.TumbleGame;
import dev.ember3d.ui.MenuList;

/**
 * The title: a new game in a valley of a fresh seed, or quit. Saving and the slots come with F3-093. A line above the
 * menu can say why the last game ended, such as a valley that could not be made.
 */
public final class TitleScene extends Scene {

    /** The input context of menus: {@code ui_nav}, {@code ui_confirm}, {@code ui_back}. */
    static final String MENU_INPUT = "ui";
    private final Long seed;
    private final String notice;

    public TitleScene() {
        this(null, null);
    }

    /**
     * @param seed the seed of a new game (the dev launcher's {@code --seed}), or null for a fresh one
     * @param notice a line to show above the menu, or null
     */
    public TitleScene(Long seed, String notice) {
        this.seed = seed;
        this.notice = notice;
    }

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);   // Quit to title leaves a paused game
        context.input().pushContext(MENU_INPUT);
        Table panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.pad(ui().dp(16f));
        panel.add(new Label(TumbleGame.TITLE, ui().skin(), "title")).padBottom(ui().dp(4f)).row();
        Label sub = new Label("Clear the overgrown valley, area by area", ui().skin());
        sub.setAlignment(Align.center);
        panel.add(sub).padBottom(ui().dp(12f)).row();
        if (notice != null) {
            Label line = new Label(notice, ui().skin());
            line.setWrap(true);
            line.setAlignment(Align.center);
            panel.add(line).width(ui().dp(360f)).padBottom(ui().dp(12f)).row();
        }
        MenuList menu = new MenuList(ui());
        menu.add("New game", () -> context.scenes().replace(
                new ValleyScene(seed != null ? seed : freshSeed(), false, false)));
        menu.add("Quit", () -> Gdx.app.exit());
        menu.onBack(() -> Gdx.app.exit());
        panel.add(menu).row();
        ui().root().add(panel);
        menu.focus(0);
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }

    /** A seed for a new valley, different each time. */
    public static long freshSeed() {
        return System.nanoTime() ^ 0x5DEECE66DL;
    }
}
