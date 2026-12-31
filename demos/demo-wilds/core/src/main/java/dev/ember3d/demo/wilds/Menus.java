package dev.ember3d.demo.wilds;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.app.EngineContext;
import dev.ember3d.i18n.Strings;
import dev.ember3d.land.LandSettings;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Locale;

/** The pause and its settings: how far one sees, the graphics level, the language. */
final class Menus {

    /** What the menu asks of the game. */
    interface Game {

        void save();

        boolean canLoad();

        /** @param anew or the saved one */
        void begin(boolean anew);
    }

    private static final String QUALITY = "wilds.quality";
    private static final String FAR = "wilds.far";
    /** Metres round the player that are loaded, by the setting. */
    private static final float[] REACH = {110f, 160f, 240f};
    private static final float MARGIN = 40f;
    private static final int USUAL = 1;

    private final EngineContext context;
    private final Ui ui;
    private final LandSettings land;
    private final Game game;
    private final Strings strings;
    private Table shown;

    Menus(EngineContext context, Ui ui, LandSettings land, Game game) {
        this.context = context;
        this.ui = ui;
        this.land = land;
        this.game = game;
        strings = context.strings();
    }

    /** Sets what was chosen before. */
    static void settle(EngineContext context, LandSettings land) {
        String level = context.saves().settings().getString(QUALITY, "");
        for (GraphicsLevel each : GraphicsLevel.values()) {
            if (each.name().equals(level)) {
                context.renderer().setGraphicsLevel(each);
            }
        }
        reach(land, far(context));
    }

    private static int far(EngineContext context) {
        return Math.max(0, Math.min(REACH.length - 1, context.saves().settings().getInt(FAR, USUAL)));
    }

    private static void reach(LandSettings land, int far) {
        land.reach = REACH[far];
        land.keep = REACH[far] + MARGIN;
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

    void pause(int focus) {
        close();
        MenuList menu = new MenuList(ui);
        menu.add(strings.get("resume"), this::close);
        menu.add(strings.get("save"), () -> {
            close();
            game.save();
        });
        if (game.canLoad()) {
            menu.add(strings.get("load"), () -> game.begin(false));
        }
        int far = far(context);
        int farRow = menu.size();
        menu.add(strings.get("far") + ": " + strings.get("far." + far), () -> {
            int next = (far + 1) % REACH.length;
            context.saves().settings().set(FAR, next);
            context.saveSettings();
            reach(land, next);
            pause(farRow);
        });
        GraphicsLevel[] levels = GraphicsLevel.values();
        GraphicsLevel level = context.renderer().graphicsLevel();
        menu.add(strings.get("quality") + ": " + strings.get("quality." + level.name().toLowerCase(Locale.ROOT)),
                () -> {
                    context.renderer().setGraphicsLevel(levels[(level.ordinal() + 1) % levels.length]);
                    context.saves().settings().set(QUALITY, context.renderer().graphicsLevel().name());
                    context.saveSettings();
                    pause(farRow + 1);
                });
        menu.add(strings.get("language"), () -> {
            List<String> all = strings.languages();
            strings.setLanguage(all.get((all.indexOf(strings.language()) + 1) % all.size()));
            context.saveSettings();
            pause(farRow + 2);
        });
        menu.add(strings.get("anew"), () -> game.begin(true));
        if (Gdx.app.getType() == Application.ApplicationType.Desktop) {
            menu.add(strings.get("quit"), () -> Gdx.app.exit());
        }
        menu.onBack(this::close);
        menu.focus(Math.min(focus, menu.size() - 1));
        Table panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(14f);
        panel.add(new Label(strings.get("title"), ui.skin(), "title")).left().padBottom(6f).row();
        panel.add(menu).width(240f);
        shown = new Table();
        shown.setFillParent(true);
        shown.add(panel);
        ui.stage().addActor(shown);
    }
}
