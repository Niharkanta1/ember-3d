package dev.ember3d.games.shooter;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember3d.app.EngineContext;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.input.Input;
import dev.ember3d.save.SaveData;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.RebindMenu;
import dev.ember3d.ui.TouchLayoutEditor;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.function.Supplier;

/**
 * The settings (F3-051): Sound, Controls and Graphics, a short page each. Changes apply at once; they are written when
 * the menu closes ({@link EngineContext#saveSettings()}).
 */
final class SettingsMenu {

    static final int VOLUME_STEP = 10;

    /** What the rebinding screen lists. */
    static final List<RebindMenu.Entry> KEYS = List.of(
            RebindMenu.axis("move", "up", "Move up"), RebindMenu.axis("move", "down", "Move down"),
            RebindMenu.axis("move", "left", "Move left"), RebindMenu.axis("move", "right", "Move right"),
            RebindMenu.axis("aim", "up", "Aim up"), RebindMenu.axis("aim", "down", "Aim down"),
            RebindMenu.axis("aim", "left", "Aim left"), RebindMenu.axis("aim", "right", "Aim right"),
            RebindMenu.action("fire", "Fire"), RebindMenu.action("dodge", "Dodge"),
            RebindMenu.action("interact", "Use"), RebindMenu.action("map", "Map"),
            RebindMenu.action("pause", "Pause"));

    /** What the menu works on; {@code debug} is null outside dev builds. */
    record Parts(Ui ui, Input input, Audio audio, SaveData store, boolean touch, DebugOverlay debug) {
    }

    private final Parts parts;
    private final GameSettings settings;
    private final Runnable changed;
    private final Runnable closed;
    private Table panel;
    private MenuList menu;

    private SettingsMenu(Parts parts, Runnable changed, Runnable closed) {
        this.parts = parts;
        this.settings = GameSettings.read(parts.store());
        this.changed = changed;
        this.closed = closed;
        showPages(0);
    }

    /** {@code changed} runs after each change of a {@link GameSettings} value, {@code closed} after Back. */
    static SettingsMenu open(Parts parts, Runnable changed, Runnable closed) {
        return new SettingsMenu(parts, changed, closed);
    }

    /** As {@link #open(Parts, Runnable, Runnable)} for a scene; writes the settings before {@code closed} runs. */
    static void open(EngineContext context, Ui ui, Runnable changed, Runnable closed) {
        open(new Parts(ui, context.input(), context.audio(), context.saves().settings(),
                Gdx.app.getType() == Application.ApplicationType.Android,
                context.config().devMode ? context.debug() : null), changed, () -> {
                    context.saveSettings();
                    closed.run();
                });
    }

    /** The menu on the screen. */
    MenuList menu() {
        return menu;
    }

    private void showPages(int focus) {
        begin();
        menu.add("Sound", this::showSound);
        menu.add("Controls", this::showControls);
        menu.add("Graphics", this::showGraphics);
        end("Settings", focus, () -> {
            panel.remove();
            closed.run();
        });
    }

    private void showSound() {
        begin();
        volume("Volume", AudioCategory.MASTER);
        volume("Music", AudioCategory.MUSIC);
        volume("Effects", AudioCategory.SFX);
        end("Sound", 0, () -> showPages(0));
    }

    private void volume(String label, AudioCategory category) {
        menu.addValue(label, () -> Math.round(parts.audio().volume(category) * 100f), v -> {
            parts.audio().setVolume(category, v / 100f);
            if (category != AudioCategory.MUSIC) {
                parts.audio().play("sfx.pickup");   // how loud it is now
            }
        }, 0, 100, VOLUME_STEP);
    }

    private void showControls() {
        begin();
        toggle(settings::aimHelpText, () -> settings.aimHelp = !settings.aimHelp);
        menu.add("Change keys", () -> RebindMenu.open(parts.ui(), KEYS, () -> { }));
        if (parts.touch()) {
            menu.add("Touch controls", () -> TouchLayoutEditor.open(parts.ui(), parts.input(), () -> { }));
        }
        end("Controls", 0, () -> showPages(1));
    }

    private void showGraphics() {
        begin();
        toggle(settings::resolutionText, settings::nextResolution);
        toggle(settings::shadowsText, () -> settings.shadows = (settings.shadows + 2) % 3);   // high, low, off
        DebugOverlay debug = parts.debug();
        if (debug != null) {
            menu.add("Debug overlay", () -> debug.setVisible(!debug.isVisible()));
        }
        end("Graphics", 0, () -> showPages(2));
    }

    private void toggle(Supplier<String> text, Runnable change) {
        TextButton[] button = new TextButton[1];
        button[0] = menu.add(text.get(), () -> {
            change.run();
            settings.write(parts.store());
            button[0].setText(text.get());
            changed.run();
        });
    }

    private void begin() {
        if (panel != null) {
            panel.remove();
        }
        menu = new MenuList(parts.ui());
    }

    private void end(String title, int focus, Runnable back) {
        Ui ui = parts.ui();
        menu.add("Back", back);
        menu.onBack(back);
        menu.focus(focus);
        panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(ui.dp(16f));
        panel.add(new Label(title, ui.skin(), "title")).padBottom(ui.dp(8f)).row();
        panel.add(menu).minWidth(ui.dp(320f));
        ui.root().add(panel);
    }
}
