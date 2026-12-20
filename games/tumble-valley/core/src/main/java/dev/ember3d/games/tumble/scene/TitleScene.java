package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.games.tumble.TumbleGame;
import dev.ember3d.games.tumble.save.SaveVersionException;
import dev.ember3d.games.tumble.save.ValleySave;
import dev.ember3d.games.tumble.ui.SettingsMenu;
import dev.ember3d.games.tumble.ui.TumbleSettings;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.ui.MenuList;

/**
 * The title (F3-093): Continue the saved game, a New game in a valley of a fresh seed, the Settings, or Quit. A line
 * above the menu says why a save cannot be continued (another version of the valley, a damaged file, which is kept
 * aside) or why the last game ended, such as a valley that could not be made.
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

    private ValleySave saves;
    private ValleySave.Check check;
    private Table panel;

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);   // Quit to title leaves a paused game
        context.input().pushContext(MENU_INPUT);
        boolean phone = Gdx.app.getType() == Application.ApplicationType.Android;
        TumbleSettings.read(context.saves().settings(), context.renderer().graphicsLevel(), phone)
                .apply(context.renderer());
        saves = new ValleySave(context.saves(), SectorGenerator.VERSION, GroundRule.VERSION);
        check = saves.check();
        show();
    }

    private void show() {
        EngineContext context = context();
        panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.pad(ui().dp(16f));
        panel.add(new Label(TumbleGame.TITLE, ui().skin(), "title")).padBottom(ui().dp(4f)).row();
        Label sub = new Label("Clear the overgrown valley, area by area", ui().skin());
        sub.setAlignment(Align.center);
        panel.add(sub).padBottom(ui().dp(12f)).row();
        String line1 = notice != null ? notice : check.message();
        if (line1 != null) {
            Label line = new Label(line1, ui().skin());
            line.setWrap(true);
            line.setAlignment(Align.center);
            panel.add(line).width(ui().dp(360f)).padBottom(ui().dp(12f)).row();
        }
        MenuList menu = new MenuList(ui());
        if (check.canContinue()) {
            menu.add("Continue  (" + check.summary() + ")", this::continueGame);
        }
        menu.add("New game", () -> {
            if (check.status() == ValleySave.Status.DAMAGED || check.status() == ValleySave.Status.OLD_VERSION) {
                saves.setAside();   // the old save stays as it is
            }
            context.scenes().replace(new ValleyScene(seed != null ? seed : freshSeed(), false, false));
        });
        menu.add("Settings", () -> {
            panel.remove();
            boolean phone = Gdx.app.getType() == Application.ApplicationType.Android;
            SettingsMenu.open(new SettingsMenu.Parts(ui(), context.input(), context.audio(),
                    context.saves().settings(), context.renderer().graphicsLevel(), phone,
                    context.config().devMode ? context.debug() : null),
                    () -> TumbleSettings.read(context.saves().settings(), context.renderer().graphicsLevel(), phone)
                            .apply(context.renderer()),
                    () -> {
                        context.saveSettings();
                        show();
                    });
        });
        menu.add("Quit", () -> Gdx.app.exit());
        menu.onBack(() -> Gdx.app.exit());
        panel.add(menu).row();
        ui().root().add(panel);
        menu.focus(0);
    }

    private void continueGame() {
        try {
            context().scenes().replace(new ValleyScene(saves.read()));
        } catch (SaveVersionException | IllegalStateException e) {
            panel.remove();
            check = saves.check();
            show();
        }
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
