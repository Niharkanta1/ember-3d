package dev.ember3d.demo.racing;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.vehicle.Racer;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.TouchLayoutEditor;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The menu before a race, the pause and the result. */
final class Menus {

    static final String QUALITY = "racing.quality";
    private static final float WIDE = 260f;

    private final EngineContext context;
    private final Ui ui;
    private final Records records;
    private final Strings strings;
    /** Starts a race with it; null: back to the menu. */
    private final Consumer<Setup> go;
    private Setup setup;
    private Table shown;

    Menus(EngineContext context, Ui ui, Records records, Setup setup, Consumer<Setup> go) {
        this.context = context;
        this.ui = ui;
        this.records = records;
        this.setup = setup;
        this.go = go;
        strings = context.strings();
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
        menu.add(strings.get("race"), () -> go.accept(setup));
        menu.add(strings.get("track") + ": " + strings.get(setup.map()), () -> choose(new Setup(
                Setup.HARBOUR.equals(setup.map()) ? Setup.PASS : Setup.HARBOUR, setup.car(), setup.laps(),
                setup.skill(), setup.autoGas()), 1));
        menu.add(strings.get("car") + ": " + strings.get("car." + setup.car()), () -> choose(new Setup(setup.map(),
                (setup.car() + 1) % 3, setup.laps(), setup.skill(), setup.autoGas()), 2));
        menu.addValue(strings.get("laps"), () -> setup.laps(), value -> set(new Setup(setup.map(), setup.car(), value,
                setup.skill(), setup.autoGas())), 1, 9, 1);
        menu.add(strings.get("skill") + ": " + strings.get("skill." + setup.skill()), () -> choose(new Setup(
                setup.map(), setup.car(), setup.laps(), (setup.skill() + 1) % 3, setup.autoGas()), 4));
        menu.add(strings.get("autogas") + ": " + strings.get(setup.autoGas() ? "on" : "off"), () -> choose(new Setup(
                setup.map(), setup.car(), setup.laps(), setup.skill(), !setup.autoGas()), 5));
        picture(menu, () -> title(6));
        menu.add(strings.get("language"), () -> {
            List<String> all = strings.languages();
            strings.setLanguage(all.get((all.indexOf(strings.language()) + 1) % all.size()));
            context.saveSettings();
            title(7);
        });
        if (context.input().touchControlsActive()) {
            menu.add(strings.get("buttons"), () -> {
                close();
                TouchLayoutEditor.open(ui, context.input(), () -> title(8));
            });
        }
        if (Gdx.app.getType() == Application.ApplicationType.Desktop) {
            menu.add(strings.get("quit"), () -> Gdx.app.exit());
        }
        float best = records.best(setup.map());
        show(menu, strings.get("title"), strings.format("besttrack", best > 0f ? Hud.time(best) : strings.get("none")),
                focus, true);
    }

    private void picture(MenuList menu, Runnable again) {
        GraphicsLevel[] levels = GraphicsLevel.values();
        GraphicsLevel level = context.renderer().graphicsLevel();
        menu.add(strings.get("quality") + ": " + strings.get("quality." + level.name().toLowerCase(Locale.ROOT)), () -> {
            context.renderer().setGraphicsLevel(levels[(level.ordinal() + 1) % levels.length]);
            context.saves().settings().set(QUALITY, context.renderer().graphicsLevel().name());
            context.saveSettings();
            again.run();
        });
    }

    private void set(Setup next) {
        setup = next;
        records.choose(next);
        context.saveSettings();
    }

    private void choose(Setup next, int focus) {
        set(next);
        title(focus);
    }

    void pause(int focus) {
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("resume"), this::close);
        menu.add(strings.get("again"), () -> go.accept(setup));
        picture(menu, () -> pause(2));
        menu.add(strings.get("menu"), () -> go.accept(null));
        menu.onBack(this::close);
        show(menu, strings.get("pause"), null, focus, false);
    }

    /** Who came in when; those still driving are listed without a time. */
    void result(Course course, int player) {
        StringBuilder text = new StringBuilder();
        IntArray order = course.race.order();
        for (int i = 0; i < order.size; i++) {
            int car = order.get(i);
            Racer r = course.racer(car);
            String who = car == player ? strings.get("you") : strings.get("driver." + (course.cars.indexOf(car) - 1));
            text.append(i + 1).append(".  ").append(who).append("   ").append(r.finished ? Hud.time(r.time) : "-")
                    .append(i + 1 < order.size ? "\n" : "");
        }
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("again"), () -> go.accept(setup));
        menu.add(strings.get("menu"), () -> go.accept(null));
        show(menu, strings.get("result"), text + "\n\n" + strings.format("besttrack",
                records.best(setup.map()) > 0f ? Hud.time(records.best(setup.map())) : strings.get("none")), 0, false);
    }

    private void show(MenuList menu, String title, String about, int focus, boolean left) {
        close();
        menu.focus(Math.min(focus, menu.size() - 1));
        Table panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(14f);
        panel.add(new Label(title, ui.skin(), "title")).left().padBottom(6f).row();
        if (about != null) {
            panel.add(new Label(about, ui.skin())).left().padBottom(8f).row();
        }
        ScrollPane pane = new ScrollPane(menu, ui.skin());
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float room = ui.height() - (about == null ? 90f : 120f + 18f * (about.split("\n").length - 1));
        panel.add(pane).width(WIDE).height(Math.min(room, menu.getPrefHeight() + 4f));
        shown = new Table();
        shown.setFillParent(true);
        if (left) {
            shown.left().padLeft(24f + ui.safeInsets().left());
        }
        shown.add(panel);
        ui.stage().addActor(shown);
        ui.stage().setScrollFocus(pane);
        shown.validate();
        if (menu.focused() >= 0) {
            var row = menu.getChildren().get(menu.focused());
            pane.scrollTo(0f, row.getY(), row.getWidth(), row.getHeight());
        }
    }
}
