package dev.ember3d.demo.strategy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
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
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.Selectable;
import dev.ember3d.kit.selection.Selection;
import dev.ember3d.kit.strategy.Builder;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.Construction;
import dev.ember3d.kit.strategy.Price;
import dev.ember3d.kit.strategy.Production;
import dev.ember3d.kit.strategy.Refusal;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.kit.strategy.UnitFighter;
import dev.ember3d.ui.Ui;

/** What one has, who is selected and what they can do, groups, notices and the small map. */
final class Hud {

    /** What the buttons do. */
    interface Does {
        void order(String kind);

        void build(BuildingType type);

        void meet();

        void turn();

        void drop();

        void group(int number, boolean save);

        void army();

        void idle();

        void pause();
    }

    private static final float EVERY = 0.2f;
    private static final float SAYS = 4f;
    private static final float CELL = 90f;
    private static final float HIGH = 40f;
    private static final int COLUMNS = 3;

    /** A button that costs something. */
    private record Priced(TextButton button, Price price, String type) {
    }

    private final Field field;
    private final Ui ui;
    private final Strings strings;
    private final Selection selection;
    private final Does does;
    private final World world;
    private final Table top = new Table();
    private final Table corner = new Table();
    private final Table middle = new Table();
    private final Table bottom = new Table();
    private final Table left = new Table();
    private final Table panel = new Table();
    private final Table buttons = new Table();
    private final Label stock;
    private final Label who;
    private final Label more;
    private final Label notice;
    private final Label hint;
    private final Array<Priced> priced = new Array<>();
    private int cells;
    private float wait;
    private float says;
    private boolean changed = true;
    private boolean choosing;
    private boolean placing;
    private int shownState = -1;

    Hud(Field field, Ui ui, Strings strings, Selection selection, SmallMap map, Does does) {
        this.field = field;
        this.ui = ui;
        this.strings = strings;
        this.selection = selection;
        this.does = does;
        world = field.world;
        stock = new Label("", ui.skin());
        who = new Label("", ui.skin(), "title");
        more = new Label("", ui.skin());
        notice = new Label("", ui.skin());
        hint = new Label("", ui.skin());
        hint.setColor(1f, 0.9f, 0.5f, 1f);
        for (Table each : new Table[] {top, corner, middle, bottom, left}) {
            each.setFillParent(true);
            each.setTouchable(Touchable.childrenOnly);
            ui.stage().addActor(each);
        }
        Table money = new Table(ui.skin());
        money.setBackground("panel");
        money.add(stock).pad(2f, 8f, 2f, 8f);
        top.top().left().add(money);
        corner.top().right().add(button("pause", "II", does::pause)).size(44f, 34f);
        middle.top().add(notice).row();
        middle.add(hint);
        notice.setAlignment(Align.center);
        notice.setTouchable(Touchable.disabled);
        hint.setTouchable(Touchable.disabled);
        panel.setSkin(ui.skin());
        panel.setBackground("panel");
        panel.setTouchable(Touchable.enabled);
        panel.pad(5f);
        panel.add(who).left().row();
        panel.add(more).left().padBottom(3f).row();
        panel.add(buttons).left();
        bottom.bottom().right().add(panel);
        left.bottom().left();
        Table groups = new Table();
        groups.add(button("army", strings.get("army"), does::army)).size(58f, 32f).pad(1f).row();
        groups.add(button("idle", strings.get("idle"), does::idle)).size(58f, 32f).pad(1f).row();
        for (int i = 1; i <= 3; i++) {
            int number = i;
            TextButton b = new TextButton(Integer.toString(i), ui.skin());
            b.addListener(new ActorGestureListener() {
                @Override
                public void tap(InputEvent event, float x, float y, int count, int button) {
                    does.group(number, false);
                }

                @Override
                public boolean longPress(Actor actor, float x, float y) {
                    does.group(number, true);
                    return true;
                }
            });
            groups.add(b).size(58f, 30f).pad(1f).row();
        }
        left.add(groups).left().bottom().row();
        left.add(map).size(112f, 112f).left().pad(4f);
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
        for (Table each : new Table[] {top, corner, middle, bottom, left}) {
            each.setVisible(on);
        }
    }

    void say(String line, boolean bad) {
        notice.setText(line);
        notice.setColor(bad ? Color.valueOf("ff8a70") : Color.WHITE);
        says = SAYS;
    }

    /** What the next tap is for; empty for nothing. */
    void hint(String line) {
        if (!hint.textEquals(line)) {
            hint.setText(line);
        }
    }

    /** Others are selected. */
    void changed() {
        changed = true;
        choosing = false;
    }

    /** The buttons of all buildings instead of the orders. */
    void choose(boolean on) {
        choosing = on;
        changed = true;
    }

    /** The buttons for the building in hand. */
    void placing(boolean on) {
        changed |= placing != on;
        placing = on;
    }

    boolean choosing() {
        return choosing;
    }

    /** In words, why something cannot be done. */
    String why(Refusal refusal, String missing) {
        return switch (refusal) {
            case NONE -> "";
            case NOT_HERE -> strings.get("no.OTHER");
            case NEEDS_BUILDING, TOO_EXPENSIVE -> strings.format("no." + refusal, strings.get(missing));
            default -> strings.get("no." + refusal);
        };
    }

    void update(float delta) {
        top.pad(4f).padLeft(4f + ui.safeInsets().left());
        corner.pad(4f).padRight(4f + ui.safeInsets().right());
        middle.padTop(40f);
        bottom.pad(4f).padRight(4f + ui.safeInsets().right());
        left.pad(2f).padLeft(2f + ui.safeInsets().left());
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

    /** Changes when other buttons are due although the same are selected. */
    private int state() {
        if (selection.size() != 1 || !world.has(selection.get(0), Building.class)) {
            return 0;
        }
        Production p = world.get(selection.get(0), Production.class);
        return (field.buildings.finished(selection.get(0)) ? 1 : 2) + (p == null ? 0 : 4 + 4 * Math.min(1, p.size()));
    }

    private void fill() {
        buttons.clearChildren();
        priced.clear();
        cells = 0;
        panel.setVisible(placing || selection.size() > 0);
        if (placing) {
            who.setText(strings.get("build"));
            more.setText("");
            cell(button("turn", strings.get("turn"), does::turn));
            cell(button("back", strings.get("back"), does::drop));
            return;
        }
        if (selection.size() == 0) {
            return;
        }
        int first = selection.get(0);
        if (choosing) {
            for (String name : field.types.buildings()) {
                BuildingType type = field.types.building(name);
                cell(priced(name, type.price(), () -> does.build(type)));
            }
            cell(button("back", strings.get("back"), () -> choose(false)));
        } else if (world.has(first, Unit.class)) {
            boolean fight = has(UnitFighter.class);
            if (has(Builder.class)) {
                cell(button("build", strings.get("build"), () -> choose(true)));
            }
            if (fight) {
                cell(button("attack", strings.get("attack"), () -> does.order(Order.ATTACK_MOVE)));
                cell(button("patrol", strings.get("patrol"), () -> does.order(Order.PATROL)));
                cell(button("hold", strings.get("hold"), () -> does.order(Order.HOLD)));
            }
            cell(button("stop", strings.get("stop"), () -> does.order(Order.STOP)));
        } else if (world.has(first, Building.class) && own(first)) {
            building(first);
        }
    }

    private boolean own(int e) {
        Team t = world.get(e, Team.class);
        return t != null && t.id == selection.team();
    }

    private void building(int e) {
        if (!field.buildings.finished(e)) {
            cell(button("cancel", strings.get("cancel"), () -> field.buildings.cancel(e)));
            return;
        }
        for (String unit : field.buildings.type(e).makes()) {
            cell(priced(unit, field.types.unit(unit).price(), () -> make(e, unit)));
        }
        Production p = world.get(e, Production.class);
        if (p != null) {
            cell(button("meet", strings.get("meet"), does::meet));
            if (p.size() > 0) {
                cell(button("cancel", strings.get("cancel"), () -> field.production.cancel(e, p.size() - 1)));
            }
        }
    }

    private void make(int building, String unit) {
        Refusal r = field.production.check(building, unit);
        if (r == Refusal.NONE) {
            field.production.tryQueue(building, unit);
        } else {
            say(why(r, r == Refusal.TOO_EXPENSIVE
                    ? field.stocks.of(selection.team()).missing(field.types.unit(unit).price()) : ""), true);
        }
        wait = 0f;
    }

    private TextButton priced(String name, Price price, Runnable action) {
        StringBuilder text = new StringBuilder(strings.get(name));
        for (int i = 0; i < price.size(); i++) {
            text.append(i == 0 ? "\n" : " ").append(price.amount(i)).append(strings.get(price.kind(i)).charAt(0));
        }
        TextButton b = button(name, text.toString(), action);
        priced.add(new Priced(b, price, name));
        return b;
    }

    private void cell(TextButton b) {
        buttons.add(b).size(CELL, HIGH).pad(1f);
        if (++cells % COLUMNS == 0) {
            buttons.row();
        }
    }

    private boolean has(Class<?> component) {
        for (int i = 0; i < selection.size(); i++) {
            if (world.has(selection.get(i), component)) {
                return true;
            }
        }
        return false;
    }

    private void texts() {
        int team = selection.team();
        int used = field.production.used(team);
        int room = field.production.room(team);
        stock.setText(strings.get("wood") + " " + field.stocks.of(team).get("wood") + "    " + strings.get("gold") + " "
                + field.stocks.of(team).get("gold") + "    " + strings.get("room") + " " + used + "/" + room);
        for (Priced p : priced) {
            p.button().getLabel().setColor(field.stocks.of(team).has(p.price()) ? Color.WHITE : Color.GRAY);
        }
        if (placing || selection.size() == 0) {
            return;
        }
        int first = selection.get(0);
        if (selection.size() > 1) {
            who.setText(strings.format("many", selection.size()));
            more.setText(kinds());
            return;
        }
        ResourceNode node = world.get(first, ResourceNode.class);
        Unit unit = world.get(first, Unit.class);
        Building building = world.get(first, Building.class);
        String name = node != null ? node.kind : unit != null ? unit.type : building != null ? building.type
                : world.get(first, Selectable.class).kind;
        Construction site = world.get(first, Construction.class);
        who.setText(node != null ? strings.format("nodes", strings.get(name), node.left) : site != null
                ? strings.format("site", strings.get(name), Math.round(site.progress * 100f)) : strings.get(name));
        Health h = world.get(first, Health.class);
        Production p = world.get(first, Production.class);
        String line = h == null ? "" : (h.current < 0 ? h.max : h.current) + "/" + h.max;
        if (p != null && p.size() > 0) {
            line += "    " + strings.get(p.get(0).name()) + " " + Math.round(p.progress() * 100f) + "%"
                    + (p.size() > 1 ? "  +" + (p.size() - 1) : "");
        }
        more.setText(line);
    }

    /** So many of each. */
    private String kinds() {
        StringBuilder out = new StringBuilder();
        for (String kind : field.types.units()) {
            int n = 0;
            for (int i = 0; i < selection.size(); i++) {
                Unit u = world.get(selection.get(i), Unit.class);
                n += u != null && u.type.equals(kind) ? 1 : 0;
            }
            if (n > 0) {
                out.append(out.length() == 0 ? "" : ", ").append(n).append(' ').append(strings.get(kind));
            }
        }
        return out.toString();
    }
}
