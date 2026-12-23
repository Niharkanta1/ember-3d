package dev.ember3d.demo.strategy;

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
import dev.ember3d.save.SaveData;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Locale;

/** The title, the pause and the result. */
final class Menus {

    static final int SLOT = 0;
    private static final String QUALITY = "strategy.quality";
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

    static Setup chosen(EngineContext context) {
        SaveData s = context.saves().settings();
        String map = s.getString("strategy.map", Setup.FORDS);
        return new Setup(Setup.PASS.equals(map) ? map : Setup.FORDS,
                Math.floorMod(s.getInt("strategy.skill", 0), 3),
                Math.floorMod(s.getInt("strategy.colour", 0), Show.COLOURS.length));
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
        Setup s = chosen(context);
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("play"), () -> go(new MatchScene(s, null)));
        LoadResult saved = context.saves().load(SLOT);
        menu.add(strings.get("load"), () -> go(new MatchScene(Save.setup(saved.data()), saved.data())));
        menu.setDisabled(1, !saved.ok());
        menu.add(strings.get("map") + ": " + strings.get(s.map()), () -> choose(new Setup(
                Setup.FORDS.equals(s.map()) ? Setup.PASS : Setup.FORDS, s.skill(), s.colour()), 2));
        menu.add(strings.get("skill") + ": " + strings.get("skill." + s.skill()), () -> choose(new Setup(s.map(),
                (s.skill() + 1) % 3, s.colour()), 3));
        menu.add(strings.get("colour") + ": " + strings.get("colour." + s.colour()), () -> choose(new Setup(s.map(),
                s.skill(), (s.colour() + 1) % Show.COLOURS.length), 4));
        picture(menu, () -> title(5));
        menu.add(strings.get("language"), () -> {
            List<String> all = strings.languages();
            strings.setLanguage(all.get((all.indexOf(strings.language()) + 1) % all.size()));
            context.saveSettings();
            title(6);
        });
        if (Gdx.app.getType() == Application.ApplicationType.Desktop) {
            menu.add(strings.get("quit"), () -> Gdx.app.exit());
        }
        show(menu, strings.get("title"), null, focus);
    }

    private void choose(Setup s, int focus) {
        context.saves().settings().set("strategy.map", s.map()).set("strategy.skill", s.skill())
                .set("strategy.colour", s.colour());
        context.saveSettings();
        title(focus);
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

    void result(Setup setup, boolean won, float seconds, Field.Count mine, Field.Count theirs) {
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("again"), () -> go(new MatchScene(setup, null)));
        menu.add(strings.get("menu"), () -> go(new TitleScene()));
        show(menu, strings.get(won ? "won" : "lost"), strings.format("result", Math.round(seconds / 60f), mine.made,
                theirs.made, mine.lost, theirs.lost, mine.built, theirs.built, mine.gathered, theirs.gathered), 0);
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
