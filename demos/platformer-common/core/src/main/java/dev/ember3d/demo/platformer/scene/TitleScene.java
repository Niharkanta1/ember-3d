package dev.ember3d.demo.platformer.scene;

import com.badlogic.gdx.Gdx;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer.ui.GameSettings;
import dev.ember3d.demo.platformer.ui.MenuPanel;
import dev.ember3d.demo.platformer.ui.SettingsMenu;
import dev.ember3d.ui.MenuList;

/** The title: play, settings, quit, and the best time. */
final class TitleScene extends Scene {

    private static final int SETTINGS_ENTRY = 1;
    private static final String ENVIRONMENT = "env.meadow";

    private final PlatformerGame game;
    private MenuPanel panel;

    TitleScene(PlatformerGame game) {
        this.game = game;
    }

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);
        context.input().pushContext(MenuPanel.INPUT_CONTEXT);
        GameSettings.read(context.saves().settings()).apply(context.renderer());
        context.renderer().environment().show(ENVIRONMENT);
        context.renderer().camera().direction.set(0f, 0.1f, -1f).nor();
        showMenu(0);
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }

    private void showMenu(int focus) {
        MenuList menu = new MenuList(ui());
        menu.add("Play", () -> context().scenes().replace(game.playLevel()));
        menu.add("Settings", () -> {
            panel.close();
            new SettingsMenu(context(), ui(), game.keys(), game.turnsCamera(), () -> showMenu(SETTINGS_ENTRY));
        });
        menu.add("Quit", () -> Gdx.app.exit());
        menu.onBack(() -> Gdx.app.exit());
        float best = game.bestSeconds(context().saves());
        panel = best > 0f ? new MenuPanel(ui(), game.title(), menu, focus, game.goal(), "Best time: " + TimeText.of(best))
                : new MenuPanel(ui(), game.title(), menu, focus, game.goal());
    }
}
