package dev.ember3d.demo.sim;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.app.Transition;
import dev.ember3d.i18n.Strings;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SlotInfo;
import dev.ember3d.save.SlotState;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Locale;

/** The title, the slots, the pause and the end of the second winter. */
final class Menus {

    private static final String QUALITY = "sim.quality";
    private static final float WIDE = 270f;

    private final EngineContext context;
    private final Ui ui;
    private final Strings strings;
    private Table shown;
    private boolean leaving;

    Menus(EngineContext context, Ui ui) {
        this.context = context;
        this.ui = ui;
        strings = context.strings();
    }

    /** What the player chose before. */
    static void settle(EngineContext context) {
        String level = context.saves().settings().getString(QUALITY, "");
        String asked = System.getProperty("level", level);
        for (GraphicsLevel each : GraphicsLevel.values()) {
            if (each.name().equalsIgnoreCase(asked)) {
                context.renderer().setGraphicsLevel(each);
            }
        }
    }

    boolean open() {
        return shown != null;
    }

    void close() {
        if (shown != null) {
            shown.remove();
            shown = null;
        }
    }

    void title(int focus) {
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("new"), () -> slots(false));
        menu.add(strings.get("load"), () -> slots(true));
        boolean any = false;
        for (SlotInfo each : context.saves().slots().subList(0, SimDemo.SLOTS)) {
            any |= each.state() == SlotState.OK;
        }
        menu.setDisabled(1, !any);
        picture(menu, () -> title(2));
        menu.add(strings.get("language"), () -> {
            List<String> all = strings.languages();
            strings.setLanguage(all.get((all.indexOf(strings.language()) + 1) % all.size()));
            context.saveSettings();
            title(3);
        });
        if (Gdx.app.getType() == Application.ApplicationType.Desktop) {
            menu.add(strings.get("quit"), () -> Gdx.app.exit());
        }
        show(menu, strings.get("title"), null, focus);
    }

    /** Which of the three valleys: to go on in, or to begin a new one instead of. */
    private void slots(boolean load) {
        MenuList menu = new MenuList(ui);
        List<SlotInfo> all = context.saves().slots();
        for (int i = 0; i < SimDemo.SLOTS; i++) {
            SlotInfo s = all.get(i);
            int slot = s.slot();
            boolean there = s.state() == SlotState.OK;
            menu.add((slot + 1) + ": " + (there ? s.summary() : strings.get("empty")), () -> {
                if (!load) {
                    go(new ValleyScene(SimDemo.MAP, slot, null));
                    return;
                }
                LoadResult saved = context.saves().load(slot);
                if (saved.ok()) {
                    go(new ValleyScene(SimDemo.MAP, slot, saved.data()));
                }
            });
            menu.setDisabled(i, load && !there);
        }
        menu.add(strings.get("back"), () -> title(load ? 1 : 0));
        menu.onBack(() -> title(load ? 1 : 0));
        show(menu, strings.get(load ? "load" : "new"), load ? null : strings.get("overwrites"), 0);
    }

    private void picture(MenuList menu, Runnable again) {
        GraphicsLevel[] levels = GraphicsLevel.values();
        GraphicsLevel level = context.renderer().graphicsLevel();
        String now = strings.get("quality." + level.name().toLowerCase(Locale.ROOT));
        menu.add(strings.get("quality") + ": " + now, () -> {
            context.renderer().setGraphicsLevel(levels[(level.ordinal() + 1) % levels.length]);
            context.saves().settings().set(QUALITY, context.renderer().graphicsLevel().name());
            context.saveSettings();
            again.run();
        });
    }

    void pause(int focus, Runnable save, boolean touch) {
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("resume"), this::close);
        menu.add(strings.get("save"), () -> {
            save.run();
            close();
        });
        picture(menu, () -> pause(2, save, touch));
        menu.add(strings.get("menu"), () -> go(new TitleScene()));
        menu.onBack(this::close);
        show(menu, strings.get("pause"), strings.get(touch ? "helpTouch" : "helpMouse"), focus);
    }

    void goal(boolean reached, int people, int meals) {
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("goOn"), this::close);
        menu.add(strings.get("menu"), () -> go(new TitleScene()));
        show(menu, strings.get(reached ? "reached" : "missed"), strings.format(reached ? "reached.text"
                : "missed.text", people, meals, Valley.GOAL_PEOPLE, Valley.GOAL_MEALS), 0);
    }

    private void go(Scene next) {
        if (!leaving) {
            leaving = true;
            close();
            context.scenes().replace(next, Transition.fade(0.3f));
        }
    }

    private void show(MenuList menu, String title, String about, int focus) {
        close();
        menu.focus(Math.min(focus, menu.size() - 1));
        Table panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(14f);
        panel.add(new Label(title, ui.skin(), "title")).left().padBottom(6f).row();
        float text = 0f;
        if (about != null) {
            Label label = new Label(about, ui.skin());
            label.setWrap(true);
            panel.add(label).width(WIDE).left().padBottom(8f).row();
            label.setWidth(WIDE);
            label.layout();
            text = label.getPrefHeight() + 8f;
        }
        ScrollPane pane = new ScrollPane(menu, ui.skin());
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        panel.add(pane).width(WIDE).height(Math.min(ui.height() - 80f - text, menu.getPrefHeight() + 4f));
        shown = new Table();
        shown.setFillParent(true);
        shown.add(panel);
        ui.stage().addActor(shown);
        ui.stage().setScrollFocus(pane);
    }
}
