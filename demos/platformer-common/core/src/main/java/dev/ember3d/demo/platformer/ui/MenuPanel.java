package dev.ember3d.demo.platformer.ui;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;

/** A titled panel in the middle of the screen: some lines of text over a menu. */
public final class MenuPanel {

    /** The input context of menus: {@code ui_nav}, {@code ui_confirm} and {@code ui_back}. */
    public static final String INPUT_CONTEXT = "ui";
    private static final float WIDTH_DP = 320f;

    private final Table panel;

    /**
     * Shows the panel.
     *
     * @param focus the menu's entry that has the focus, from 0
     */
    public MenuPanel(Ui ui, String title, MenuList menu, int focus, String... lines) {
        panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(ui.dp(16f));
        panel.add(new Label(title, ui.skin(), "title")).padBottom(ui.dp(8f)).row();
        for (String line : lines) {
            panel.add(new Label(line, ui.skin())).padBottom(ui.dp(4f)).row();
        }
        menu.focus(focus);
        panel.add(menu).minWidth(ui.dp(WIDTH_DP)).padTop(ui.dp(4f));
        Table centred = new Table();
        centred.setFillParent(true);
        centred.add(panel);
        ui.stage().addActor(centred);
    }

    public void close() {
        panel.getParent().remove();
    }
}
