package dev.ember3d.games.tumble.ui;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.core.Time;
import dev.ember3d.input.Input;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A titled panel over the dimmed game with a few lines and a menu (F3-093): the upgrade station, the end of a game and
 * the victory. While it is open the game's time stands and the menus take the input ({@code ui_nav},
 * {@code ui_confirm}, {@code ui_back}).
 */
public final class MenuPanel {

    /** The input context of menus. */
    public static final String MENU_INPUT = "ui";

    private final Time time;
    private final Input input;
    private Table full;
    private MenuList menu;

    private MenuPanel(Time time, Input input) {
        this.time = time;
        this.input = input;
    }

    /**
     * Opens the panel.
     *
     * @param items adds the menu's entries
     * @param back what Back does; null for none
     */
    public static MenuPanel open(Ui ui, Time time, Input input, String title, List<String> lines,
            Consumer<MenuList> items, Runnable back) {
        MenuPanel p = new MenuPanel(Objects.requireNonNull(time, "time"), Objects.requireNonNull(input, "input"));
        time.setPaused(true);
        input.pushContext(MENU_INPUT);
        Table panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(ui.dp(16f));
        panel.add(new Label(title, ui.skin(), "title")).padBottom(ui.dp(8f)).row();
        for (String line : lines) {
            Label l = new Label(line, ui.skin());
            l.setAlignment(Align.center);
            panel.add(l).padBottom(ui.dp(4f)).row();
        }
        p.menu = new MenuList(ui);
        items.accept(p.menu);
        if (back != null) {
            p.menu.onBack(back);
        }
        panel.add(p.menu).minWidth(ui.dp(360f)).padTop(ui.dp(6f));
        p.full = new Table();
        p.full.setFillParent(true);
        p.full.setBackground(ui.skin().newDrawable("white", 0f, 0f, 0f, 0.45f));
        p.full.add(panel);
        ui.stage().addActor(p.full);
        p.menu.focus(0);
        return p;
    }

    public boolean isOpen() {
        return full != null;
    }

    /** The menu (tests). */
    public MenuList menu() {
        return menu;
    }

    /** Takes the panel away and lets the game go on. */
    public void close() {
        if (full == null) {
            return;
        }
        full.remove();
        full = null;
        input.popContext();
        time.setPaused(false);
    }
}
