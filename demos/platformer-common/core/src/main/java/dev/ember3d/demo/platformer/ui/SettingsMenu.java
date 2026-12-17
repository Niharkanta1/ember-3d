package dev.ember3d.demo.platformer.ui;

import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember3d.app.EngineContext;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.RebindMenu;
import dev.ember3d.ui.TouchLayoutEditor;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.function.Supplier;

/** Sound, controls and graphics on one page. Changes apply at once and are saved when the menu closes. */
public final class SettingsMenu {

    private static final int VOLUME_STEP = 10;

    private final EngineContext context;
    private final Ui ui;
    private final List<RebindMenu.Entry> keys;
    private final boolean turnsCamera;
    private final Runnable closed;
    private final GameSettings settings;
    private final MenuPanel panel;

    /**
     * Opens the menu.
     *
     * @param keys what the player can bind to other keys
     * @param turnsCamera whether there is a camera to set
     * @param closed runs after Back
     */
    public SettingsMenu(EngineContext context, Ui ui, List<RebindMenu.Entry> keys, boolean turnsCamera, Runnable closed) {
        this.context = context;
        this.ui = ui;
        this.keys = keys;
        this.turnsCamera = turnsCamera;
        this.closed = closed;
        this.settings = GameSettings.read(context.saves().settings());
        this.panel = new MenuPanel(ui, "Settings", menu(), 0);
    }

    private MenuList menu() {
        MenuList menu = new MenuList(ui);
        addVolume(menu, "Volume", AudioCategory.MASTER);
        addVolume(menu, "Effects", AudioCategory.SFX);
        addToggle(menu, settings::resolutionText, settings::nextResolution);
        addToggle(menu, settings::shadowsText, settings::toggleShadows);
        if (turnsCamera) {
            menu.addValue("Camera speed", settings::cameraSpeed, percent -> {
                settings.setCameraSpeed(percent);
                settings.write(context.saves().settings());
            }, GameSettings.SLOWEST_CAMERA, GameSettings.FASTEST_CAMERA, GameSettings.CAMERA_SPEED_STEP);
            addToggle(menu, settings::cameraInvertedText, settings::toggleCameraInverted);
            addToggle(menu, settings::cameraReturnsText, settings::toggleCameraReturns);
        }
        menu.add("Change keys", () -> RebindMenu.open(ui, keys, () -> { }));
        if (context.input().touchControlsActive()) {
            menu.add("Touch controls", () -> TouchLayoutEditor.open(ui, context.input(), () -> { }));
        }
        menu.add("Back", this::close);
        menu.onBack(this::close);
        return menu;
    }

    private void addVolume(MenuList menu, String label, AudioCategory category) {
        Audio audio = context.audio();
        menu.addValue(label, () -> Math.round(audio.volume(category) * 100f), value -> {
            audio.setVolume(category, value / 100f);
            audio.play("sfx.coin");   // how loud it is now
        }, 0, 100, VOLUME_STEP);
    }

    private void addToggle(MenuList menu, Supplier<String> text, Runnable change) {
        TextButton[] button = new TextButton[1];
        button[0] = menu.add(text.get(), () -> {
            change.run();
            settings.write(context.saves().settings());
            settings.apply(context.renderer());
            button[0].setText(text.get());
        });
    }

    private void close() {
        context.saveSettings();
        panel.close();
        closed.run();
    }
}
