package dev.ember3d.demo.rpg;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.quests.Objective;
import dev.ember3d.kit.quests.Quest;
import dev.ember3d.kit.quests.QuestState;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.ui.ConfirmDialog;
import dev.ember3d.ui.MenuList;
import dev.ember3d.ui.TouchLayoutEditor;
import dev.ember3d.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** The bag, the quests, the smith's wares, the pause and the settings (F3-137): a list, and what its entry means. */
final class Screens {

    /** What is shown. */
    enum Screen { NONE, BAG, QUESTS, TRADE, PAUSE, SETTINGS }

    /** What the scene does for the pause menu. */
    interface Game {
        void save();

        boolean canLoad();

        void load();

        void begin();

        void turning(int percent);
    }

    static final String TURN = "rpg.turn";
    static final int USUAL_TURN = 100;
    private static final String[] SHOWN = {"damage", "armour", "speed"};
    private static final int WIDE = 250;
    private static final int LISTED = 6;

    private final EngineContext context;
    private final Ui ui;
    private final Place place;
    private final Story story;
    private final Game game;
    private final Strings strings;
    /** What the text beside the list says of each entry. */
    private final List<Supplier<String>> details = new ArrayList<>();
    private Table shown;
    private MenuList menu;
    private Label detail;
    private int focused;
    private Screen screen = Screen.NONE;

    Screens(EngineContext context, Ui ui, Place place, Game game) {
        this.context = context;
        this.ui = ui;
        this.place = place;
        this.game = game;
        story = place.story;
        strings = context.strings();
    }

    Screen screen() {
        return screen;
    }

    boolean open() {
        return screen != Screen.NONE;
    }

    void close() {
        show(Screen.NONE);
    }

    void show(Screen next) {
        show(next, 0);
    }

    private void show(Screen next, int focus) {
        if (shown != null) {
            shown.remove();
            shown = null;
        }
        screen = next;
        details.clear();
        focused = -1;
        if (next == Screen.NONE) {
            return;
        }
        menu = new MenuList(ui);
        detail = new Label("", ui.skin());
        detail.setWrap(true);
        detail.setAlignment(Align.topLeft);
        switch (next) {
            case BAG -> bag();
            case QUESTS -> quests();
            case TRADE -> trade();
            case PAUSE -> pause();
            default -> settings();
        }
        menu.onBack(next == Screen.SETTINGS ? () -> show(Screen.PAUSE) : this::close);
        menu.focus(Math.min(focus, menu.size() - 1));
        lay(next);
    }

    private void lay(Screen next) {
        Table panel = new Table(ui.skin());
        panel.setBackground("panel");
        panel.pad(14f);
        panel.add(new Label(strings.get("screen." + next.name().toLowerCase(Locale.ROOT)), ui.skin(), "title"))
                .left().colspan(2).padBottom(8f).row();
        boolean two = !details.isEmpty();
        ScrollPane pane = new ScrollPane(menu, ui.skin());
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float tall = Math.min(ui.height() - 170f, menu.getPrefHeight() + 4f);
        panel.add(pane).width(two ? WIDE : WIDE + 40f).height(tall).top();
        if (two) {
            panel.add(detail).width(WIDE - 30f).height(tall).top().padLeft(14f);
        }
        shown = new Table();
        shown.setFillParent(true);
        shown.add(panel);
        ui.stage().addActor(shown);
        ui.stage().setScrollFocus(pane);
        scroll = pane;
        shown.validate();
    }

    private ScrollPane scroll;

    /** Each frame: the text follows the entry that has the focus. */
    void update() {
        if (!open() || menu.focused() == focused) {
            return;
        }
        focused = menu.focused();
        if (focused >= 0 && focused < menu.getChildren().size) {
            var row = menu.getChildren().get(focused);
            scroll.scrollTo(0f, row.getY(), row.getWidth(), row.getHeight());
        }
        detail.setText(focused >= 0 && focused < details.size() ? details.get(focused).get() : "");
    }

    /** An entry that shows the same screen again, as it is after it. */
    private void entry(String text, Supplier<String> about, Runnable action) {
        int index = menu.size();
        Screen mine = screen;
        menu.add(text, () -> {
            action.run();
            if (screen == mine) {
                show(mine, index);
            }
        });
        details.add(about);
    }

    private void leave(String key, Screen to) {
        menu.add(strings.get(key), () -> show(to));
    }

    private String item(String id) {
        return strings.get(story.items.get(id).name());
    }

    // ---- The bag -------------------------------------------------------------------------------------------------

    private void bag() {
        for (String slot : story.wearable.slots()) {
            String worn = story.worn().item(slot);
            if (!worn.isEmpty()) {
                entry(item(worn) + " (" + strings.get("bag.worn") + ")", () -> strings.get("slot." + slot) + "\n\n"
                        + stats() + "\n" + strings.get("bag.off"), () -> story.gear.unequip(place.player, slot));
            }
        }
        for (int i = 0; i < story.bag().size(); i++) {
            String id = story.bag().item(i);
            int count = story.bag().countAt(i);
            String text = count > 1 ? strings.format("got", item(id), count) : item(id);
            if (story.wearable.contains(id)) {
                entry(text, () -> strings.get("slot." + story.wearable.slot(id)) + "\n\n" + compared(id) + "\n"
                        + strings.get("bag.wear"), () -> story.gear.equip(place.player, id));
            } else if (story.items.get(id).hasTag("heal")) {
                entry(text, () -> strings.get("bag.eat"), story::eat);
            } else {
                entry(text, () -> "", () -> { });
            }
        }
        leave("screen.quests", Screen.QUESTS);
        leave("menu.back", Screen.NONE);
    }

    private String stats() {
        StringBuilder out = new StringBuilder();
        for (String each : SHOWN) {
            out.append(strings.get("stat." + each)).append(": ").append(number(story.stat(each))).append('\n');
        }
        return out.toString();
    }

    /** What would change if it were worn. */
    private String compared(String id) {
        StringBuilder out = new StringBuilder();
        for (String each : SHOWN) {
            float now = story.stat(each);
            float then = story.gear.compare(place.player, id, each);
            out.append(strings.get("stat." + each)).append(": ").append(number(now));
            if (Math.abs(then - now) > 0.005f) {
                out.append(" > ").append(number(then)).append(then > now ? "  (+" : "  (")
                        .append(number(then - now)).append(')');
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static String number(float value) {
        float rounded = Math.round(value * 10f) / 10f;
        return rounded == Math.rint(rounded) ? Integer.toString((int) rounded) : Float.toString(rounded);
    }

    // ---- Quests --------------------------------------------------------------------------------------------------

    private void quests() {
        for (QuestState wanted : new QuestState[] {QuestState.OPEN, QuestState.DONE, QuestState.FAILED}) {
            for (Quest each : story.quests.quests()) {
                if (each.state() == wanted) {
                    String note = switch (wanted) {
                        case DONE -> " (" + strings.get("quests.done") + ")";
                        case FAILED -> " (" + strings.get("quests.over") + ")";
                        default -> each == story.quests.followed() ? " (" + strings.get("quests.followed") + ")" : "";
                    };
                    entry(strings.get(each.title()) + note, () -> about(each), () -> {
                        if (each.state() == QuestState.OPEN) {
                            story.quests.follow(each.id());
                        }
                    });
                }
            }
        }
        if (details.isEmpty()) {
            entry(strings.get("screen.bag"), () -> strings.get("quests.none"), () -> show(Screen.BAG));
        } else {
            leave("screen.bag", Screen.BAG);
        }
        leave("menu.back", Screen.NONE);
    }

    private String about(Quest quest) {
        StringBuilder out = new StringBuilder(quest.text().isEmpty() ? "" : strings.get(quest.text())).append('\n');
        if (quest.state() == QuestState.OPEN) {
            for (Objective each : quest.objectives()) {
                out.append(each.met() ? "\n+ " : "\n- ").append(strings.get(each.text()));
                if (each.need() > 1) {
                    out.append(' ').append(Math.min(each.have(), each.need())).append('/').append(each.need());
                }
                if (each.optional()) {
                    out.append(" (").append(strings.get("quests.optional")).append(')');
                }
            }
            if (quest != story.quests.followed()) {
                out.append("\n\n").append(strings.get("quests.follow"));
            }
        }
        return out.toString();
    }

    // ---- The smith -----------------------------------------------------------------------------------------------

    private void trade() {
        for (Shop.Offer each : story.smith.offers) {
            String id = each.item();
            entry(strings.format("trade.buy", each.price()) + ": " + (each.count() > 1
                    ? strings.format("got", item(id), each.count()) : item(id)), () -> coins() + worth(id), () -> {
                if (!story.smith.buy(id)) {
                    story.say.accept(strings.get("trade.poor"));
                }
            });
        }
        for (Shop.Offer each : story.smith.offers) {
            if (story.smith.pays(each) > 0 && story.bag().count(each.item()) >= each.count()) {
                entry(strings.format("trade.sell", story.smith.pays(each)) + ": " + item(each.item()), this::coins,
                        () -> story.smith.sell(each.item()));
            }
        }
        leave("menu.back", Screen.NONE);
    }

    private String coins() {
        return strings.format("trade.coins", story.bag().count(story.smith.coin)) + "\n\n";
    }

    private String worth(String id) {
        return story.wearable.contains(id) ? compared(id) : "";
    }

    // ---- Pause and settings --------------------------------------------------------------------------------------

    private void pause() {
        menu.add(strings.get("menu.on"), this::close);
        leave("screen.bag", Screen.BAG);
        leave("screen.quests", Screen.QUESTS);
        menu.add(strings.get("menu.wait"), () -> {
            place.waitUntil((place.clock.hour() + 1f) % 24f);
            close();
        });
        menu.add(strings.get("menu.save"), () -> {
            game.save();
            show(Screen.PAUSE, 4);
        });
        menu.add(strings.get("menu.load"), game::load);
        menu.setDisabled(menu.size() - 1, !game.canLoad());
        leave("menu.settings", Screen.SETTINGS);
        menu.add(strings.get("menu.new"), () -> ConfirmDialog.show(ui, strings.get("menu.sure"), strings.get("yes"),
                strings.get("no"), game::begin));
    }

    private void settings() {
        menu.add(strings.get("menu.language"), () -> {
            List<String> all = strings.languages();
            strings.setLanguage(all.get((all.indexOf(strings.language()) + 1) % all.size()));
            changed(0);
        });
        GraphicsLevel[] levels = GraphicsLevel.values();
        GraphicsLevel level = context.renderer().graphicsLevel();
        String quality = strings.get("quality." + level.name().toLowerCase(Locale.ROOT));
        menu.add(strings.format("menu.quality", quality), () -> {
            context.renderer().setGraphicsLevel(levels[(level.ordinal() + 1) % levels.length]);
            context.saves().settings().set(QUALITY, context.renderer().graphicsLevel().name());
            changed(1);
        });
        menu.addValue(strings.get("menu.volume"),
                () -> Math.round(context.audio().volume(AudioCategory.MASTER) * 100f),
                value -> context.audio().setVolume(AudioCategory.MASTER, value / 100f), 0, 100, 10);
        menu.addValue(strings.get("menu.turn"), () -> context.saves().settings().getInt(TURN, USUAL_TURN), value -> {
            context.saves().settings().set(TURN, value);
            game.turning(value);
        }, 50, 200, 25);
        if (context.input().touchControlsActive()) {
            menu.add(strings.get("menu.touch"), () -> TouchLayoutEditor.open(ui, context.input(), () -> { }));
        }
        menu.add(strings.get("menu.back"), () -> {
            context.saveSettings();
            show(Screen.PAUSE);
        });
    }

    static final String QUALITY = "rpg.quality";

    private void changed(int focus) {
        context.saveSettings();
        show(Screen.SETTINGS, focus);
    }
}
