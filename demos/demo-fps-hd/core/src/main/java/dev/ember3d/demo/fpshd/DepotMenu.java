package dev.ember3d.demo.fpshd;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember3d.i18n.Strings;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;

/** The menu before the start and while the game waits (F3-165): the rifle's sight, on, again, out. */
final class DepotMenu {

    /** What the menu asks the scene to do. */
    interface Actions {

        void goOn();

        void again();

        void nextSight();

        int sight();

        void quit();
    }

    private final Table panel;

    /** @param start before the game: it has the choice of the sight, and nothing to go on with */
    DepotMenu(Ui ui, Strings strings, Actions actions, boolean start) {
        MenuList menu = new MenuList(ui);
        menu.add(strings.get(start ? "depot.begin" : "menu.on"), actions::goOn);
        if (start) {
            TextButton[] sight = new TextButton[1];
            sight[0] = menu.add(sight(strings, actions), () -> {
                actions.nextSight();
                sight[0].setText(sight(strings, actions));
            });
        } else {
            menu.add(strings.get("menu.again"), actions::again);
        }
        menu.add(strings.get("menu.quit"), actions::quit);
        menu.onBack(actions::goOn);
        menu.focus(0);
        panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(ui.dp(14f));
        panel.add(new Label(strings.get(start ? "depot.title" : "menu.paused"), ui.skin(), "title"))
                .padBottom(ui.dp(8f)).row();
        panel.add(menu).minWidth(ui.dp(340f));
        ui.root().add(panel);
    }

    private static String sight(Strings strings, Actions actions) {
        return strings.format("depot.sight", strings.get("depot.sight." + Loadout.SIGHTS[actions.sight()]));
    }

    void close() {
        panel.remove();
    }
}
