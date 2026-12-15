package dev.ember3d.games.shooter;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.save.SlotState;
import dev.ember3d.ui.ConfirmDialog;
import dev.ember3d.ui.MenuList;

/**
 * The title (F3-044): the three save slots (GD3-001, "The run"). An empty slot starts a new world (a random seed, or
 * the dev launcher's {@code --seed}); a filled one opens Continue and Delete; a damaged one can only be deleted. Delete
 * asks first ({@link ConfirmDialog}).
 */
final class TitleScene extends Scene {

    /** The input context of menus (F3-051), pushed while one is open: {@code ui_nav}, {@code ui_confirm}, {@code ui_back}. */
    static final String MENU_INPUT = "ui";
    static final String DELETE_QUESTION = "Delete this world? It cannot be undone.";

    private final ShooterGame.Options options;
    private final String notice;
    private Table panel;

    TitleScene(ShooterGame.Options options) {
        this(options, null);
    }

    /** With a line to show above the slots, such as why a save could not be resumed. */
    TitleScene(ShooterGame.Options options, String notice) {
        this.options = options;
        this.notice = notice;
    }

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);   // Quit to title leaves a paused run
        context.input().pushContext(MENU_INPUT);
        if (options.resume) {
            RunSave.Slot slot = RunSave.read(context.saves(), options.slot);
            options.resume = false;   // once: back at the title the player chooses
            if (slot.filled()) {
                play(RunScene.Start.resume(slot));
                return;
            }
        }
        context.audio().playMusic(RunMusic.TITLE, RunMusic.FADE_IN);
        showSlots(0);
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }

    /** The slot list, with the {@code focus}th entry focused. */
    void showSlots(int focus) {
        MenuList menu = new MenuList(ui());
        for (int i = 1; i <= ShooterGame.SLOTS; i++) {
            RunSave.Slot slot = RunSave.read(context().saves(), i);
            menu.add(slotLabel(slot), () -> choose(slot));
        }
        menu.add("Settings", () -> {
            panel.remove();
            SettingsMenu.open(context(), ui(), () -> { }, () -> showSlots(ShooterGame.SLOTS));
        });
        menu.add("Quit", () -> Gdx.app.exit());
        menu.onBack(() -> Gdx.app.exit());
        show(menu, focus, null);
    }

    /** What a slot's entry says. */
    static String slotLabel(RunSave.Slot slot) {
        String head = "Slot " + slot.index() + ":  ";
        return switch (slot.state()) {
            case OK -> head + "Continue  (" + slot.describe() + ")";
            case EMPTY -> head + "New world";
            case TOO_NEW -> head + "Saved by a newer version";
            case DAMAGED -> head + "Damaged save";
        };
    }

    private void choose(RunSave.Slot slot) {
        if (slot.state() == SlotState.EMPTY) {
            play(RunScene.Start.fresh(slot.index(), options.seed));
            return;
        }
        MenuList menu = new MenuList(ui());
        if (slot.filled()) {
            menu.add("Continue", () -> play(RunScene.Start.resume(slot)));
        }
        menu.add("Delete", () -> ConfirmDialog.show(ui(), DELETE_QUESTION, "Delete", "Keep", () -> {
            RunSave.delete(context().saves(), slot.index());
            showSlots(slot.index() - 1);
        }));
        menu.add("Back", () -> showSlots(slot.index() - 1));
        menu.onBack(() -> showSlots(slot.index() - 1));
        show(menu, 0, "Slot " + slot.index() + ":  " + (slot.filled() ? slot.describe() : "damaged save"));
    }

    private void play(RunScene.Start start) {
        context().scenes().replace(new RunScene(start, 0));
    }

    /** The panel with {@code menu}; {@code heading} (or null) names the slot being chosen. */
    private void show(MenuList menu, int focus, String heading) {
        if (panel != null) {
            panel.remove();
        }
        panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.pad(ui().dp(16f));
        panel.add(new Label("Ember Shooter", ui().skin(), "title")).padBottom(ui().dp(4f)).row();
        Label sub = new Label("Clear the sector, find the key, defeat the Warden", ui().skin());
        sub.setAlignment(Align.center);
        panel.add(sub).padBottom(ui().dp(12f)).row();
        if (notice != null) {
            panel.add(new Label(notice, ui().skin())).padBottom(ui().dp(8f)).row();
        }
        if (heading != null) {
            panel.add(new Label(heading, ui().skin())).padBottom(ui().dp(8f)).row();
        }
        if (options.seed != null && heading == null) {
            panel.add(new Label("New worlds use seed " + options.seed, ui().skin())).padBottom(ui().dp(8f)).row();
        }
        menu.focus(focus);
        panel.add(menu).minWidth(ui().dp(300f));
        ui().root().add(panel);
    }
}
