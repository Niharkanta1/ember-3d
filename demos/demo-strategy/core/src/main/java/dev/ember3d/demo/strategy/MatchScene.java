package dev.ember3d.demo.strategy;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.StrategyCamera;
import dev.ember3d.camera.StrategyCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.i18n.Strings;
import dev.ember3d.input.Gestures;
import dev.ember3d.input.Input;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Selection;
import dev.ember3d.kit.selection.SelectionChanged;
import dev.ember3d.kit.selection.SelectionControls;
import dev.ember3d.kit.selection.SelectionOverlay;
import dev.ember3d.kit.selection.SelectionRings;
import dev.ember3d.kit.strategy.BuildCheck;
import dev.ember3d.kit.strategy.BuildPlacer;
import dev.ember3d.kit.strategy.BuildSystem;
import dev.ember3d.kit.strategy.Builder;
import dev.ember3d.kit.strategy.BuildingFinished;
import dev.ember3d.kit.strategy.BuildingGone;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.CommanderGaveUp;
import dev.ember3d.kit.strategy.FogOfWar;
import dev.ember3d.kit.strategy.Gatherer;
import dev.ember3d.kit.strategy.Production;
import dev.ember3d.kit.strategy.Refusal;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.kit.strategy.UnitFighter;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SlotMeta;
import java.util.Locale;

/** A match against the computer. */
final class MatchScene extends Scene implements Hud.Does {

    private static final Log LOG = Log.get("strategy");
    private static final String MEET = "meet";
    private static final float QUIET = 14f;
    private static final int GROUPS = 9;

    private final Setup setup;
    private final SaveData saved;
    Field field;
    StrategyCamera camera;
    BuildPlacer placer;
    private Input input;
    private Strings strings;
    private Selection selection;
    private SelectionControls controls;
    private SmallMap map;
    private SelectionOverlay overlay;
    private Hud hud;
    private Menus menus;
    private Gestures gestures;
    private Pilot pilot;
    private boolean touch;
    private boolean asked;
    private boolean over;
    private boolean leaving;
    private int gaveUp;
    private int step;
    private float seconds;
    private float quiet;
    private int lastIdle = World.NONE;
    private Order seen;
    private final Vector2 finger = new Vector2();
    private final Vector2 axis = new Vector2();
    private final Vector2 touched = new Vector2(Float.NaN, 0f);
    private final Ray ray = new Ray();
    private final Vector3 at = new Vector3();
    private final IntArray some = new IntArray();

    /** @param saved a match that was saved, or null for a new one */
    MatchScene(Setup setup, SaveData saved) {
        this.setup = setup;
        this.saved = saved;
    }

    @Override
    protected void enter(EngineContext context) {
        final long begun = System.nanoTime();
        context.time().setPaused(false);
        context.time().setTimeScale(1f);
        Menus.settle(context);
        input = context.input();
        strings = context.strings();
        touch = Gdx.app.getType() == Application.ApplicationType.Android || "build".equals(StrategyDemo.run)
                || Boolean.getBoolean("touch");
        field = new Field(world(), context.assets(), context.prefabs(), context.events(), setup.map());
        boolean crowd = "crowd".equals(StrategyDemo.run);
        if (!crowd) {
            field.play(Field.THEY, setup.played(), System.nanoTime());
        }
        context.renderer().environment().show(field.level.environment());
        FogOfWar eyes = field.fog.of(Field.ME).hideOthers(true)
                .shade(context.renderer().groundShade(), 0.5f, 0.12f);
        camera(context);
        selection = new Selection(world(), context.events(), Field.ME);
        controls = new SelectionControls(world(), input, context.time(), context.renderer().camera(), selection,
                field.orders).setGround(field.ground::heightAt);
        controls.touch = touch;
        gestures = new Gestures(input, context.time());
        world().addSystem(new SelectionRings(world(), selection, controls, context.time(), "model.ring",
                "material.mark").setGround(field.ground::heightAt));
        placer = new BuildPlacer(world(), field.buildings, context.prefabs(), Field.ME, "model.tile", "material.mark",
                "material.mark");
        Show show = new Show(field, eyes, context.time(), context.audio(), setup);
        world().addSystem(show);
        context.audio().setDefaultDistances(18f, 60f);
        context.audio().listenFromCamera();
        Drawable white = ui().skin().getDrawable("white");
        overlay = new SelectionOverlay(world(), selection, controls, context.renderer().camera(),
                context.time(), white);
        ui().stage().addActor(overlay);
        map = new SmallMap(field, eyes, show, context.renderer().camera(), white, this::mapTapped);
        hud = new Hud(field, ui(), strings, selection, map, this);
        menus = new Menus(context, ui());
        if (saved == null) {
            field.begin();
        } else {
            Save.load(field, saved);
            seconds = saved.getFloat("seconds", 0f);
        }
        listen(context);
        if (StrategyDemo.run != null) {
            pilot = new Pilot(this, StrategyDemo.run);
            pilot.begin();
        }
        context.renderer().materials().warmUp(world());
        String line = String.format(Locale.ROOT, "%s: ready after %.0f ms", setup.map(),
                (System.nanoTime() - begun) / 1e6);
        LOG.info(line);
        if (pilot != null) {
            StrategyDemo.out.accept(line);
        }
    }

    private void camera(EngineContext context) {
        camera = world().add(world().create(), new StrategyCamera());
        camera.bounds = new Rectangle(-field.half + 6f, -field.half + 6f, field.half * 2f - 12f,
                field.half * 2f - 12f);
        camera.fingerDrag = touch;
        camera.screenEdge = !touch && pilot == null && StrategyDemo.run == null;
        camera.dragAction = "drag";
        camera.zoom = touch ? 0.3f : 0.4f;
        Transform t = world().get(field.start(Field.ME), Transform.class);
        camera.jumpTo(t.position.x, t.position.z);
        world().addSystem(new StrategyCameraSystem(world(), context.renderer().camera(), context.time(), input)
                .setGround(field.ground::heightAt));
    }

    private void listen(EngineContext context) {
        context.events().on(SelectionChanged.class, e -> hud.changed());
        context.events().on(CommanderGaveUp.class, e -> gaveUp = e.team());
        context.events().on(BuildingFinished.class, e -> {
            if (e.team() == Field.ME && field.news()) {
                hud.say(strings.format("finished", strings.get(e.type())), false);
                context.audio().play("sound.done");
            }
        });
        context.events().on(BuildingGone.class, e -> {
            if (e.team() == Field.ME && field.news() && e.finished()) {
                hud.say(strings.format("lostBuilding", strings.get(e.type())), true);
            }
        });
        context.events().on(Damaged.class, this::hurt);
    }

    private void hurt(Damaged e) {
        Team t = world().isAlive(e.target()) ? world().get(e.target(), Team.class) : null;
        if (t == null || t.id != Field.ME || quiet > 0f) {
            return;
        }
        Vector3 p = world().get(e.target(), Transform.class).position;
        quiet = QUIET;
        map.alarm(p.x, p.z);
        hud.say(strings.get("underAttack"), true);
        context().audio().play("sound.alarm", 0.6f, 1f, 0f);
    }

    private void mapTapped(float x, float z, boolean right) {
        if (right && !touch) {
            field.orders.give(selection.units(), Order.at(Order.MOVE, x, z), input.pressed("add"));
        } else {
            camera.jumpTo(x, z);
        }
    }

    // ---- Each frame ------------------------------------------------------------------------------------------------

    @Override
    protected void update(float delta) {
        ask(menus.open());
        context().time().setPaused(menus.open() && !over);
        hud.show(!menus.open());
        overlay.setSize(ui().width(), ui().height());
        gestures.update();
        if (pilot != null) {
            pilot.update(delta);
        }
        if (menus.open()) {
            controls.enabled = false;
            camera.move.setZero();
            camera.turn = 0f;
            return;
        }
        seconds += delta;
        quiet -= delta;
        keys();
        boolean building = placer.type() != null;
        controls.enabled = !building;
        camera.fingerDrag = touch && !(building && placer.type().line());
        if (building) {
            place();
        }
        controls.update();
        clicked();
        hud.placing(placer.type() != null);
        hud.hint(hint());
        hud.update(delta);
        if (++step % 60 == 0 && !over) {
            judge();
        }
    }

    private void keys() {
        input.axis2("camera", axis);
        camera.move.set(axis);
        camera.turn = input.axis("swing");
        if (input.justPressed("pause")) {
            back();
        }
        if (input.justPressed("attack")) {
            order(Order.ATTACK_MOVE);
        } else if (input.justPressed("patrol")) {
            order(Order.PATROL);
        } else if (input.justPressed("hold")) {
            order(Order.HOLD);
        } else if (input.justPressed("stop")) {
            order(Order.STOP);
        }
        if (input.justPressed("build") && field.units(Field.ME, Builder.class, some).notEmpty()) {
            if (!selected(Builder.class)) {
                idle();
            }
            hud.choose(true);
        }
        if (input.justPressed("turn")) {
            turn();
        }
        if (input.justPressed("home")) {
            home();
        }
        if (input.justPressed("army")) {
            army();
        }
        if (input.justPressed("idle")) {
            idle();
        }
        for (int i = 1; i <= GROUPS; i++) {
            if (input.justPressed("group" + i)) {
                group(i, input.pressed("ctrl"));
            }
        }
    }

    /** Goes one step back, or to the pause. */
    private void back() {
        if (placer.type() != null) {
            placer.end();
        } else if (controls.armed() != null) {
            controls.arm(null);
        } else if (hud.choosing()) {
            hud.choose(false);
        } else {
            pause();
        }
    }

    private void home() {
        some.clear();
        field.buildings.of(Field.ME, some);
        if (some.notEmpty()) {
            Vector3 p = world().get(some.first(), Transform.class).position;
            camera.glideTo(p.x, p.z, 0.3f);
        }
    }

    private String hint() {
        if (placer.type() != null) {
            BuildCheck c = placer.check();
            return c == null || c.ok() ? strings.format(touch ? "sayBuildTouch" : "sayBuild",
                    strings.get(placer.type().name())) : hud.why(c.refusal(), c.missing());
        }
        String armed = controls.armed();
        return armed == null ? "" : strings.get(armed.equals(MEET) ? "sayMeet" : armed.equals(Order.PATROL)
                ? "sayPatrol" : "sayAttack");
    }

    /** What a click did that is not for units: where new ones go, and that nothing is selected any more. */
    private void clicked() {
        Order last = controls.lastOrder();
        if (last == seen || last == null) {
            return;
        }
        seen = last;
        context().audio().play("sound.order", 0.35f, 1f, 0f);
        int first = selection.size() == 0 ? World.NONE : selection.get(0);
        if (first == World.NONE || world().has(first, Unit.class)) {
            return;
        }
        if (own(first) && world().has(first, Production.class) && (!touch || last.is(MEET))) {
            field.production.setPlace(first, last.x(), last.z(), last.target());
        } else if (touch) {
            selection.clear();
        }
    }

    private boolean own(int e) {
        Team t = world().get(e, Team.class);
        return t != null && t.id == Field.ME;
    }

    // ---- The building in hand --------------------------------------------------------------------------------------

    private void place() {
        BuildingType type = placer.type();
        boolean found = false;
        if (!touch || type.line() && input.pointerDown(0) || gestures.tapped(finger)) {
            input.pointerRay(ray);
            found = SelectionControls.groundUnder(ray, field.ground::heightAt, at);
        }
        if (!touch) {
            if (found) {
                placer.pointAt(at.x, at.z);
            }
            if (input.pointerJustDown(0)) {
                placer.press();
            }
            if (input.pointerJustUp(0)) {
                build();
            }
            if (input.justPressed("order")) {
                placer.end();
            }
        } else if (type.line()) {
            if (found) {
                placer.pointAt(at.x, at.z);
                if (input.pointerJustDown(0)) {
                    placer.press();
                }
            } else if (input.pointerJustUp(0)) {
                build();
            } else if (!Float.isNaN(touched.x)) {
                placer.pointAt(touched.x, touched.y);
            }
            if (found) {
                touched.set(at.x, at.z);
            }
        } else if (found) {
            boolean again = Vector2.dst(at.x, at.z, touched.x, touched.y) < Math.max(type.width(0), type.depth(0)) / 2f;
            if (again) {
                placer.press();
                build();
            } else {
                touched.set(at.x, at.z);
                placer.pointAt(at.x, at.z);
            }
        } else if (!Float.isNaN(touched.x)) {
            placer.pointAt(touched.x, touched.y);
        }
    }

    private void build() {
        BuildingType type = placer.type();
        BuildCheck check = placer.check();
        some.clear();
        if (!placer.release(some)) {
            if (check != null && !check.ok()) {
                hud.say(hud.why(check.refusal(), check.missing()), true);
                context().audio().play("sound.no", 0.5f, 1f, 0f);
            }
            return;
        }
        for (int i = 0; i < some.size; i++) {
            Vector3 p = world().get(some.get(i), Transform.class).position;
            field.orders.give(selection.units(), Order.to(BuildSystem.BUILD, world().ref(some.get(i)), p.x, p.z),
                    i > 0);
        }
        context().audio().play("sound.order", 0.35f, 1f, 0f);
        if (!type.line() && !input.pressed("add")) {
            placer.end();
            hud.choose(false);
        }
        touched.x = Float.NaN;
    }

    @Override
    public void build(BuildingType type) {
        if (!selected(Builder.class)) {
            return;
        }
        String missing = field.stocks.of(Field.ME).missing(type.price());
        if (missing != null) {
            hud.say(hud.why(Refusal.TOO_EXPENSIVE, missing), true);
            return;
        }
        for (String need : type.needs()) {
            if (field.buildings.count(Field.ME, need) == 0) {
                hud.say(hud.why(Refusal.NEEDS_BUILDING, need), true);
                return;
            }
        }
        touched.x = Float.NaN;
        placer.begin(type);
    }

    @Override
    public void turn() {
        if (placer.type() != null) {
            placer.turn();
        }
    }

    @Override
    public void drop() {
        placer.end();
    }

    // ---- Orders and groups -----------------------------------------------------------------------------------------

    private boolean selected(Class<?> with) {
        for (int i = 0; i < selection.size(); i++) {
            if (world().has(selection.get(i), with)) {
                return own(selection.get(i));
            }
        }
        return false;
    }

    @Override
    public void order(String kind) {
        if (!selected(Unit.class)) {
            return;
        }
        if (kind.equals(Order.HOLD) || kind.equals(Order.STOP)) {
            field.orders.give(selection.units(), Order.of(kind), false);
        } else {
            controls.arm(kind);
        }
    }

    @Override
    public void meet() {
        controls.arm(MEET);
    }

    @Override
    public void group(int number, boolean save) {
        if (save) {
            selection.saveGroup(number);
            return;
        }
        some.clear();
        some.addAll(selection.units());
        selection.loadGroup(number);
        if (selection.size() > 0 && selection.units().equals(some)) {   // twice: look at them
            Vector3 p = world().get(selection.get(0), Transform.class).position;
            camera.glideTo(p.x, p.z, 0.3f);
        }
    }

    @Override
    public void army() {
        field.units(Field.ME, UnitFighter.class, some);
        for (int i = some.size - 1; i >= 0; i--) {
            if (world().has(some.get(i), Gatherer.class)) {
                some.removeIndex(i);
            }
        }
        if (some.notEmpty()) {
            selection.set(some);
        }
    }

    /** The next worker without an order. */
    @Override
    public void idle() {
        field.units(Field.ME, Gatherer.class, some);
        int from = some.indexOf(lastIdle) + 1;
        for (int i = 0; i < some.size; i++) {
            int e = some.get((from + i) % some.size);
            OrderQueue q = world().get(e, OrderQueue.class);
            if (q != null && q.now() == null) {
                lastIdle = e;
                selection.set(e);
                Vector3 p = world().get(e, Transform.class).position;
                camera.glideTo(p.x, p.z, 0.3f);
                return;
            }
        }
    }

    // ---- The end, and menus ----------------------------------------------------------------------------------------

    @Override
    public void pause() {
        if (!over) {
            menus.pause(0, this::save, touch);
        }
    }

    private void save() {
        SaveData data = Save.save(field, setup, seconds);
        boolean ok = context().saves().save(Menus.SLOT, new SlotMeta(setup.map(), seconds, strings.get(setup.map())),
                data).ok();
        hud.say(strings.get(ok ? "saved" : "notSaved"), !ok);
    }

    private void judge() {
        if (pilot != null && !pilot.judged()) {
            return;
        }
        boolean lost = gaveUp == Field.ME || field.out(Field.ME);
        boolean won = gaveUp == Field.THEY || field.out(Field.THEY);
        if (!lost && !won) {
            return;
        }
        over = true;
        placer.end();
        context().audio().play(won ? "sound.won" : "sound.lost");
        menus.result(setup, won, seconds, field.counts[Field.ME], field.counts[Field.THEY]);
        if (pilot != null) {
            pilot.ended(won, seconds);
        }
    }

    /** Menus have the keys to themselves. */
    private void ask(boolean open) {
        if (asked != open) {
            asked = open;
            if (open) {
                input.pushContext("ui");
            } else {
                input.popContext();
            }
        }
    }

    @Override
    protected void exit() {
        ask(false);
        context().time().setPaused(false);
        context().time().setTimeScale(1f);
        context().renderer().groundShade().clear();
        if (map != null) {
            map.dispose();
        }
    }

    // ---- For the pilot ---------------------------------------------------------------------------------------------

    EngineContext engine() {
        return context();
    }

    World all() {
        return world();
    }

    dev.ember3d.ui.Ui screen() {
        return ui();
    }

    int chosen() {
        return selection.size() == 0 ? World.NONE : selection.get(0);
    }

    boolean armed() {
        return controls.armed() != null;
    }

}
