package dev.ember3d.games.tumble.ui;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.input.Input;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.save.SaveData;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.RebindMenu;
import dev.ember3d.ui.TouchLayoutEditor;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The settings (F3-093, as F3-051): Graphics, Sound and Controls, a short page each. Every change is written into the
 * settings store and {@code changed} runs at once, so it applies while the menu is open; {@code closed} runs after
 * Back, where the store is written to disk.
 */
public final class SettingsMenu {

    public static final int VOLUME_STEP = 10;

    /** What the rebinding screen lists. */
    static final List<RebindMenu.Entry> KEYS = List.of(
            RebindMenu.axis("move", "up", "Move up"), RebindMenu.axis("move", "down", "Move down"),
            RebindMenu.axis("move", "left", "Move left"), RebindMenu.axis("move", "right", "Move right"),
            RebindMenu.action("fire", "Fire"), RebindMenu.action("jump", "Jump"),
            RebindMenu.action("switch", "Next weapon"), RebindMenu.action("interact", "Use"),
            RebindMenu.action("map", "Map"), RebindMenu.action("pause", "Pause"));

    /**
     * What the menu works on: the store of settings, the device's own graphics level, whether it is a touch phone,
     * and the debug overlay of a dev build (null otherwise).
     */
    public record Parts(Ui ui, Input input, Audio audio, SaveData store, GraphicsLevel device, boolean touch,
            DebugOverlay debug) {
    }

    private final Parts parts;
    private final TumbleSettings settings;
    private final Runnable changed;
    private final Runnable closed;
    private Table panel;
    private MenuList menu;

    private SettingsMenu(Parts parts, Runnable changed, Runnable closed) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.settings = TumbleSettings.read(parts.store(), parts.device(), parts.touch());
        this.changed = Objects.requireNonNull(changed, "changed");
        this.closed = Objects.requireNonNull(closed, "closed");
        showPages(0);
    }

    /** Opens the menu over what is on the screen. */
    public static SettingsMenu open(Parts parts, Runnable changed, Runnable closed) {
        return new SettingsMenu(parts, changed, closed);
    }

    /** The settings as the menu left them. */
    public TumbleSettings settings() {
        return settings;
    }

    /** The menu on the screen (tests). */
    public MenuList menu() {
        return menu;
    }

    private void showPages(int focus) {
        begin();
        menu.add("Graphics", this::showGraphics);
        menu.add("Sound", this::showSound);
        menu.add("Controls", this::showControls);
        end("Settings", focus, () -> {
            panel.remove();
            panel = null;
            closed.run();
        });
    }

    private void showGraphics() {
        begin();
        toggle(settings::graphicsText, settings::nextGraphics);
        toggle(settings::resolutionText, settings::nextResolution);
        DebugOverlay debug = parts.debug();
        if (debug != null) {
            menu.add("Debug overlay", () -> debug.setVisible(!debug.isVisible()));
        }
        end("Graphics", 0, () -> showPages(0));
    }

    private void showSound() {
        begin();
        volume("Volume", AudioCategory.MASTER);
        volume("Music", AudioCategory.MUSIC);
        volume("Effects", AudioCategory.SFX);
        end("Sound", 0, () -> showPages(1));
    }

    private void volume(String label, AudioCategory category) {
        menu.addValue(label, () -> Math.round(parts.audio().volume(category) * 100f), v -> {
            parts.audio().setVolume(category, v / 100f);
            if (category != AudioCategory.MUSIC) {
                parts.audio().play("sfx.hit");   // how loud it is now
            }
        }, 0, 100, VOLUME_STEP);
    }

    private void showControls() {
        begin();
        toggle(settings::aimText, settings::nextAim);
        toggle(settings::markerText, () -> settings.landingMarker = !settings.landingMarker);
        menu.add("Change keys", () -> RebindMenu.open(parts.ui(), KEYS, () -> { }));
        if (parts.touch()) {
            menu.add("Touch controls", () -> TouchLayoutEditor.open(parts.ui(), parts.input(), () -> { }));
        }
        end("Controls", 0, () -> showPages(2));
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
        panel.add(menu).minWidth(ui.dp(340f));
        ui.root().add(panel);
    }
}
