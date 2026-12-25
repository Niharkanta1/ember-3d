package dev.ember3d.demo.sim;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.ecs.World;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.common.GameSpeed;
import dev.ember3d.kit.selection.Selection;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.Colonist;
import dev.ember3d.kit.strategy.Construction;
import dev.ember3d.kit.strategy.Heap;
import dev.ember3d.kit.strategy.Notice;
import dev.ember3d.kit.strategy.Price;
import dev.ember3d.kit.strategy.Refusal;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.Workplace;
import dev.ember3d.ui.Ui;
import java.util.Locale;

/** The date and the goods, how fast it goes, notices, and one panel: who is selected, what to build, or the work. */
final class Hud {

    /** The kinds of work whose priority the player sets. */
    static final String[] WORK = {"build", "gather", "farm", "cook", "craft", "carry"};

    enum Page { NONE, BUILD, WORK }

    /** What the buttons do. */
    interface Does {
        void build(BuildingType type);

        void turn();

        void drop();

        void look(float x, float z, int entity);

        void pause();
    }

    private static final float EVERY = 0.2f;
    private static final float SAYS = 4f;
    private static final float CELL = 92f;
    private static final float PRICED = 168f;
    private static final float HIGH = 38f;
    private static final int COLUMNS = 3;
    private static final int LINES = 4;
    private static final Color BAD = Color.valueOf("ff8a70");

    private record Priced(TextButton button, BuildingType type) {
    }

    private final Valley valley;
    private final Ui ui;
    private final Strings strings;
    private final Selection selection;
    private final GameSpeed speed;
    private final Does does;
    private final World world;
    private final Table top = new Table();
    private final Table corner = new Table();
    private final Table middle = new Table();
    private final Table left = new Table();
    private final Table bottom = new Table();
    private final Table panel = new Table();
    private final Table buttons = new Table();
    private final Label date;
    private final Label goods;
    private final Label who;
    private final Label more;
    private final Label notice;
    private final Label hint;
    private final TextButton[] speeds = new TextButton[GameSpeed.FASTEST + 1];
    private final TextButton[] lines = new TextButton[LINES];
    private final Notice.Kind[] lineKinds = new Notice.Kind[LINES];
    private final Label[] priorities = new Label[WORK.length];
    private final Array<Priced> priced = new Array<>();
    private Page page = Page.NONE;
    private int cells;
    private int turnOf;
    private float wait;
    private float says;
    private boolean changed = true;
    private boolean placing;
    private int shownState = -1;

    Hud(Valley valley, Ui ui, Strings strings, Selection selection, GameSpeed speed, Does does) {
        this.valley = valley;
        this.ui = ui;
        this.strings = strings;
        this.selection = selection;
        this.speed = speed;
        this.does = does;
        world = valley.world;
        date = new Label("", ui.skin());
        goods = new Label("", ui.skin());
        who = new Label("", ui.skin(), "title");
        more = new Label("", ui.skin());
        notice = new Label("", ui.skin());
        hint = new Label("", ui.skin());
        hint.setColor(1f, 0.9f, 0.5f, 1f);
        for (Table each : new Table[] {top, corner, middle, left, bottom}) {
            each.setFillParent(true);
            each.setTouchable(Touchable.childrenOnly);
            ui.stage().addActor(each);
        }
        Table money = new Table(ui.skin());
        money.setBackground("panel");
        money.add(date).left().pad(2f, 8f, 0f, 8f).row();
        money.add(goods).left().pad(0f, 8f, 2f, 8f);
        top.top().left().add(money).left().row();
        for (int i = 0; i < LINES; i++) {
            int line = i;
            lines[i] = button("notice" + i, "", () -> look(lineKinds[line]));
            lines[i].getLabel().setColor(BAD);
            lines[i].setVisible(false);
            top.add(lines[i]).left().height(28f).padTop(2f).row();
        }
        corner.top().right();
        for (int i = 0; i < speeds.length; i++) {
            int to = i;
            speeds[i] = button("speed" + i, i == 0 ? "II" : Integer.toString(i), () -> speed.set(to));
            corner.add(speeds[i]).size(38f, 34f).pad(1f);
        }
        corner.add(button("pause", strings.get("menu.short"), does::pause)).size(58f, 34f).padLeft(8f);
        middle.top().add(notice).row();
        middle.add(hint);
        notice.setAlignment(Align.center);
        notice.setTouchable(Touchable.disabled);
        hint.setTouchable(Touchable.disabled);
        left.bottom().left();
        left.add(button("build", strings.get("build"), () -> toggle(Page.BUILD))).size(CELL, HIGH).pad(1f).row();
        left.add(button("work", strings.get("work"), () -> toggle(Page.WORK))).size(CELL, HIGH).pad(1f);
        panel.setSkin(ui.skin());
        panel.setBackground("panel");
        panel.setTouchable(Touchable.enabled);
        panel.pad(5f);
        panel.add(who).left().row();
        panel.add(more).left().padBottom(3f).row();
        panel.add(buttons).left();
        bottom.bottom().right().add(panel);
    }

    private TextButton button(String name, String label, Runnable action) {
        TextButton b = new TextButton(label, ui.skin());
        b.setName(name);
        b.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                if (!b.isDisabled()) {
                    action.run();
                }
            }
        });
        return b;
    }

    void show(boolean on) {
        for (Table each : new Table[] {top, corner, middle, left, bottom}) {
            each.setVisible(on);
        }
    }

    void say(String line, boolean bad) {
        notice.setText(line);
        notice.setColor(bad ? BAD : Color.WHITE);
        says = SAYS;
    }

    /** What the next tap is for; empty for nothing. */
    void hint(String line) {
        if (!hint.textEquals(line)) {
            hint.setText(line);
        }
    }

    /** Somebody else is selected. */
    void changed() {
        changed = true;
        if (selection.size() > 0) {
            page = Page.NONE;
        }
    }

    Page page() {
        return page;
    }

    void open(Page next) {
        page = next;
        changed = true;
        if (next != Page.NONE) {
            selection.clear();
        }
    }

    private void toggle(Page to) {
        open(page == to ? Page.NONE : to);
    }

    /** The buttons for the building in hand. */
    void placing(boolean on) {
        changed |= placing != on;
        placing = on;
    }

    /** In words, why something cannot be done. */
    String why(Refusal refusal, String missing) {
        return switch (refusal) {
            case NONE -> "";
            case OUTSIDE, TAKEN, TOO_STEEP, TOO_FAR -> strings.get("no." + refusal);
            case NEEDS_BUILDING, TOO_EXPENSIVE -> strings.format("no." + refusal, strings.get(missing));
            default -> strings.get("no.OTHER");
        };
    }

    /** Goes to the next place that a notice is about. */
    private void look(Notice.Kind kind) {
        Array<Notice> all = valley.people.notices();
        turnOf++;
        for (int i = 0; i < all.size; i++) {
            Notice n = all.get((turnOf + i) % all.size);
            if (n.kind() == kind) {
                does.look(n.x(), n.z(), n.entity());
                return;
            }
        }
    }

    void update(float delta) {
        float inset = ui.safeInsets().left();
        top.pad(4f).padLeft(4f + inset);
        corner.pad(4f).padRight(4f + ui.safeInsets().right());
        middle.padTop(56f);
        left.pad(4f).padLeft(4f + inset);
        bottom.pad(4f).padRight(4f + ui.safeInsets().right());
        says -= delta;
        notice.setVisible(says > 0f);
        wait -= delta;
        int state = state();
        if (changed || state != shownState) {
            shownState = state;
            changed = false;
            wait = 0f;
            fill();
        }
        if (wait <= 0f) {
            wait = EVERY;
            texts();
        }
    }

    /** Changes when other buttons are due although the same is selected. */
    private int state() {
        if (selection.size() == 0) {
            return 0;
        }
        int e = selection.get(0);
        ResourceNode n = world.get(e, ResourceNode.class);
        return n != null ? 1 + (valley.board.isMarked(e) ? 1 : 0) + (n.vanishes ? 2 : 0) + (n.left > 0 ? 4 : 0)
                : world.has(e, Building.class) && valley.buildings.finished(e) ? 9 : 10;
    }

    private void fill() {
        buttons.clearChildren();
        priced.clear();
        cells = 0;
        panel.setVisible(placing || page != Page.NONE || selection.size() > 0);
        more.setText("");
        if (placing) {
            who.setText(strings.get("build"));
            cell(button("turn", strings.get("turn"), does::turn));
            cell(button("back", strings.get("back"), does::drop));
        } else if (page == Page.BUILD) {
            who.setText(strings.get("build"));
            for (String name : valley.types.buildings()) {
                BuildingType type = valley.types.building(name);
                StringBuilder text = new StringBuilder(strings.get(name)).append('\n');
                Price price = type.price();
                for (int i = 0; i < price.size(); i++) {
                    text.append(i == 0 ? "" : " ").append(price.amount(i)).append(' ')
                            .append(strings.get(price.kind(i) + ".short"));
                }
                TextButton b = button("make." + name, text.toString(), () -> choose(type));
                priced.add(new Priced(b, type));
                cell(b);
            }
        } else if (page == Page.WORK) {
            who.setText(strings.get("work"));
            more.setText(strings.get("work.help"));
            for (int i = 0; i < WORK.length; i++) {
                row(i);
            }
        } else if (selection.size() > 0) {
            actions(selection.get(0));
        }
    }

    private void choose(BuildingType type) {
        for (String need : type.needs()) {
            if (valley.buildings.count(Valley.ME, need) == 0) {
                say(why(Refusal.NEEDS_BUILDING, need), true);
                return;
            }
        }
        String missing = valley.stock.missing(type.price());
        if (missing != null) {
            say(why(Refusal.TOO_EXPENSIVE, missing), true);
        } else {
            does.build(type);
        }
    }

    private void row(int i) {
        String kind = WORK[i];
        priorities[i] = new Label("", ui.skin());
        priorities[i].setAlignment(Align.center);
        buttons.add(new Label(strings.get("work." + kind), ui.skin())).left().width(150f);
        buttons.add(button("less." + kind, "-", () -> change(kind, -1))).size(44f, 30f).pad(1f);
        buttons.add(priorities[i]).width(28f);
        buttons.add(button("more." + kind, "+", () -> change(kind, 1))).size(44f, 30f).pad(1f).row();
    }

    private void change(String kind, int by) {
        valley.board.setPriority(kind, Math.max(0, Math.min(5, valley.board.priority(kind) + by)));
        wait = 0f;
    }

    private void actions(int e) {
        ResourceNode n = world.get(e, ResourceNode.class);
        if (n != null) {
            boolean marked = valley.board.isMarked(e);
            if (n.left > 0) {
                cell(button("mark", strings.get(marked ? "unmark" : "mark"), () -> {
                    if (marked) {
                        valley.board.unmark(e);
                    } else {
                        valley.board.mark(e);
                    }
                }));
            }
            if (!n.vanishes) {
                cell(button("clear", strings.get("clear"), () -> valley.clear(e)));
            }
        } else if (world.has(e, Building.class) && !valley.buildings.finished(e)) {
            cell(button("cancel", strings.get("cancel"), () -> valley.buildings.cancel(e)));
        }
    }

    private void cell(TextButton b) {
        buttons.add(b).size(page == Page.BUILD && !placing ? PRICED : CELL, HIGH).pad(1f);
        if (++cells % COLUMNS == 0) {
            buttons.row();
        }
    }

    private void texts() {
        float hour = valley.clock.hour();
        date.setText(strings.format("date", strings.get("season." + valley.season()), valley.dayOfSeason(),
                valley.year(), String.format(Locale.ROOT, "%d:%02d", (int) hour, (int) (hour * 6f % 6f) * 10),
                valley.everybody().size, valley.beds()));
        StringBuilder text = new StringBuilder();
        for (String good : valley.types.resources()) {
            text.append(text.length() == 0 ? "" : "   ").append(strings.get(good)).append(' ')
                    .append(valley.stock.get(good));
        }
        goods.setText(text);
        for (int i = 0; i < speeds.length; i++) {
            speeds[i].getLabel().setColor(speed.speed() == i ? Color.GOLD : Color.WHITE);
        }
        notices();
        for (Priced p : priced) {
            p.button().getLabel().setColor(valley.stock.has(p.type().price()) ? Color.WHITE : Color.GRAY);
        }
        if (page == Page.WORK) {
            for (int i = 0; i < WORK.length; i++) {
                priorities[i].setText(Integer.toString(valley.board.priority(WORK[i])));
            }
        } else if (page == Page.NONE && !placing && selection.size() > 0) {
            about(selection.get(0));
        }
    }

    private void notices() {
        Array<Notice> all = valley.people.notices();
        int used = 0;
        for (Notice.Kind kind : Notice.Kind.values()) {
            int n = 0;
            for (int i = 0; i < all.size; i++) {
                n += all.get(i).kind() == kind ? 1 : 0;
            }
            boolean night = (kind == Notice.Kind.NO_WORK || kind == Notice.Kind.NO_WORKERS)
                    && (valley.clock.hour() > 21f || valley.clock.hour() < 7f);
            if (n > 0 && used < LINES && !night) {
                lineKinds[used] = kind;
                lines[used].setText(" " + strings.get("notice." + kind) + (n > 1 ? " (" + n + ") " : " "));
                lines[used].getLabel().setColor(BAD);
                lines[used++].setVisible(true);
            }
        }
        for (int i = used; i < LINES; i++) {
            lines[i].setVisible(false);
        }
    }

    private void about(int e) {
        Colonist c = world.get(e, Colonist.class);
        ResourceNode n = world.get(e, ResourceNode.class);
        Building b = world.get(e, Building.class);
        if (c != null) {
            who.setText(world.name(e));
            String does = c.job() == null || c.state == Colonist.State.CARRYING ? strings.get("state." + c.state)
                    : strings.get("work." + (known(c.job().kind()) ? c.job().kind() : "carry"));
            more.setText(does + (c.carried > 0 ? ": " + c.carried + " " + strings.get(c.kind) : "") + "\n"
                    + strings.format("needs", percent(c.food), percent(c.rest), percent(c.joy))
                    + (c.skills.isEmpty() ? "" : "\n" + strings.format("good", strings.get("work."
                    + c.skills.substring(0, c.skills.indexOf(' '))))));
        } else if (n != null) {
            who.setText(strings.get("node." + n.kind));
            more.setText(n.left > 0 ? strings.format("holds", n.left, strings.get(n.kind))
                    : strings.format("grows", percent(valley.grown(e))));
        } else if (b != null) {
            Construction site = world.get(e, Construction.class);
            boolean finished = valley.buildings.finished(e);
            who.setText(finished || site == null ? strings.get(b.type)
                    : strings.format("site", strings.get(b.type), percent(site.progress)));
            Workplace w = world.get(e, Workplace.class);
            more.setText(finished ? strings.get("about." + b.type) + (w == null ? "" : inside(w)) : "");
        } else if (world.has(e, Heap.class)) {
            who.setText(strings.get(world.get(e, Heap.class).kind));
        }
    }

    private static boolean known(String kind) {
        for (String each : WORK) {
            if (each.equals(kind)) {
                return true;
            }
        }
        return false;
    }

    private String inside(Workplace w) {
        if (w.closed) {
            return "\n" + strings.get("winterRest");
        }
        StringBuilder text = new StringBuilder();
        for (String good : valley.types.resources()) {
            int there = w.has(good) + w.made(good);
            if (there > 0) {
                text.append(text.length() == 0 ? "\n" : "   ").append(strings.get(good)).append(' ').append(there);
            }
        }
        return text.toString();
    }

    private static int percent(float share) {
        return Math.round(share * 100f);
    }
}
