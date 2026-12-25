package dev.ember3d.demo.tps;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.i18n.Strings;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.Map;
import java.util.function.Supplier;

/** The menu while the game waits (F3-164): go on, from a saved point, graphics, sound and language. */
final class PauseMenu {

    /** What the menu asks the scene to do. {@code changed} is called after every change of a setting. */
    record Actions(Runnable goOn, Runnable fromSaved, Runnable again, Runnable changed, Runnable language, Runnable quit) {
    }

    private final Ui ui;
    private final Strings strings;
    private final Audio audio;
    private final DockGraphics graphics;
    private final Actions actions;
    private final boolean hasSaved;
    private Table panel;
    private MenuList menu;

    PauseMenu(Ui ui, Strings strings, Audio audio, DockGraphics graphics, boolean hasSaved, Actions actions) {
        this.ui = ui;
        this.strings = strings;
        this.audio = audio;
        this.graphics = graphics;
        this.hasSaved = hasSaved;
        this.actions = actions;
        main(0);
    }

    MenuList menu() {
        return menu;
    }

    void close() {
        if (panel != null) {
            panel.remove();
            panel = null;
        }
    }

    private void main(int focus) {
        begin();
        menu.add(strings.get("menu.on"), actions.goOn());
        if (hasSaved) {
            menu.add(strings.get("menu.saved"), actions.fromSaved());
        }
        menu.add(strings.get("menu.again"), actions.again());
        menu.add(strings.get("menu.graphics"), this::graphics);
        menu.add(strings.get("menu.sound"), this::sound);
        menu.add(strings.get("menu.language"), () -> {
            actions.language().run();
            main(hasSaved ? 5 : 4);
        });
        menu.add(strings.get("menu.quit"), actions.quit());
        end("menu.paused", focus, actions.goOn());
    }

    void graphics() {
        begin();
        choice(() -> strings.format("graphics.level", strings.get("graphics." + graphics.level)), () -> {
            graphics.nextLevel();
            actions.changed().run();
            graphics();   // the level has set the others
        });
        choice(() -> strings.format("graphics.samples", graphics.samples == 1 ? strings.get("value.off")
                : graphics.samples + "x"), graphics::nextSamples);
        choice(() -> strings.format("graphics.shadows", step(graphics.shadows)), graphics::nextShadows);
        choice(() -> strings.format("graphics.occlusion", step(graphics.occlusion)), graphics::nextOcclusion);
        choice(() -> strings.format("graphics.motion", strings.get(graphics.motionBlur ? "value.on" : "value.off")),
                () -> graphics.motionBlur = !graphics.motionBlur);
        menu.addValue(strings.get("graphics.exposure"), () -> graphics.brightness, v -> {
            graphics.brightness = v;
            actions.changed().run();
        }, -DockGraphics.MOST_STEPS, DockGraphics.MOST_STEPS, 1);
        menu.addValue(strings.get("graphics.view"), () -> graphics.view, v -> {
            graphics.view = v;
            actions.changed().run();
        }, DockGraphics.LEAST_VIEW, DockGraphics.MOST_VIEW, 5);
        Runnable back = () -> main(hasSaved ? 3 : 2);
        menu.add(strings.get("menu.back"), back);
        end("menu.graphics", 0, back);
    }

    private String step(int value) {
        return strings.get(value == 0 ? "value.off" : value == 1 ? "value.plain" : "value.fine");
    }

    private void sound() {
        begin();
        for (Map.Entry<String, AudioCategory> e : Map.of("sound.master", AudioCategory.MASTER, "sound.sfx",
                AudioCategory.SFX).entrySet()) {
            menu.addValue(strings.get(e.getKey()), () -> Math.round(audio.volume(e.getValue()) * 100f), v -> {
                audio.setVolume(e.getValue(), v / 100f);
                audio.play("sfx.switch");   // how loud it is now
            }, 0, 100, 10);
        }
        Runnable back = () -> main(hasSaved ? 4 : 3);
        menu.add(strings.get("menu.back"), back);
        end("menu.sound", 0, back);
    }

    private void choice(Supplier<String> text, Runnable change) {
        TextButton[] button = new TextButton[1];
        button[0] = menu.add(text.get(), () -> {
            change.run();
            if (button[0].isDescendantOf(menu)) {
                button[0].setText(text.get());
                actions.changed().run();
            }
        });
    }

    private void begin() {
        close();
        menu = new MenuList(ui);
    }

    private void end(String title, int focus, Runnable back) {
        menu.onBack(back);
        menu.focus(focus);
        panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(ui.dp(14f));
        panel.add(new Label(strings.get(title), ui.skin(), "title")).padBottom(ui.dp(8f)).row();
        panel.add(menu).minWidth(ui.dp(340f));
        ui.root().add(panel);
    }
}
