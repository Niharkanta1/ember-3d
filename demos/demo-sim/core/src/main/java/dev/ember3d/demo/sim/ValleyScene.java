package dev.ember3d.demo.sim;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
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
import dev.ember3d.kit.common.GameSpeed;
import dev.ember3d.kit.common.HourBegan;
import dev.ember3d.kit.common.SpeedChanged;
import dev.ember3d.kit.selection.Selection;
import dev.ember3d.kit.selection.SelectionChanged;
import dev.ember3d.kit.selection.SelectionControls;
import dev.ember3d.kit.selection.SelectionRings;
import dev.ember3d.kit.strategy.BuildCheck;
import dev.ember3d.kit.strategy.BuildPlacer;
import dev.ember3d.kit.strategy.BuildingFinished;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.ColonistLeft;
import dev.ember3d.render.Environments;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SlotMeta;
import java.util.Locale;
import java.util.function.Consumer;

/** The valley with somebody who decides. */
final class ValleyScene extends Scene implements Hud.Does {

    private static final Log LOG = Log.get("sim");
    private static final int SAVES_AT = 6;
    /** The camera stays over the valley, not over the hills around it. */
    private static final float RIM = 13f;

    private final String map;
    private final int slot;
    private final SaveData saved;
    Valley valley;
    GameSpeed speed;
    StrategyCamera camera;
    private Input input;
    private Strings strings;
    private Selection selection;
    private BuildPlacer placer;
    private Gestures gestures;
    private Hud hud;
    private Menus menus;
    private Pilot pilot;
    private boolean touch;
    private boolean asked;
    private boolean morning;
    private float seconds;
    private final Vector2 finger = new Vector2();
    private final Vector2 axis = new Vector2();
    private final Vector2 touched = new Vector2(Float.NaN, 0f);
    private final Ray ray = new Ray();
    private final Vector3 at = new Vector3();
    private final IntArray some = new IntArray();

    /** @param saved a valley that was saved, or null for a new one */
    ValleyScene(String map, int slot, SaveData saved) {
        this.map = map;
        this.slot = slot;
        this.saved = saved;
    }

    @Override
    protected void enter(EngineContext context) {
        final long begun = System.nanoTime();
        context.time().setPaused(false);
        Menus.settle(context);
        input = context.input();
        strings = context.strings();
        touch = Gdx.app.getType() == Application.ApplicationType.Android || Boolean.getBoolean("touch");
        valley = new Valley(world(), context.assets(), context.prefabs(), context.events(), context.time(), map);
        speed = new GameSpeed(context.time(), context.events());
        Environments light = context.renderer().environment();
        valley.clock.light(light, 5f, "env.dawn", 8f).light(light, 7.5f, "env.day", 8f)
                .light(light, 19f, "env.dusk", 8f).light(light, 21.5f, "env.night", 8f);
        camera(context);
        selection = new Selection(world(), context.events(), Valley.ME);
        gestures = new Gestures(input, context.time());
        world().addSystem(new SelectionRings(world(), selection, null, context.time(), "model.ring", "material.mark")
                .setGround(valley.ground::heightAt));
        placer = new BuildPlacer(world(), valley.buildings, context.prefabs(), Valley.ME, "model.tile",
                "material.mark", "material.mark");
        world().addSystem(new Show(valley, context));
        context.audio().setDefaultDistances(14f, 45f);
        context.audio().listenFromCamera();
        hud = new Hud(valley, ui(), strings, selection, speed, this);
        menus = new Menus(context, ui());
        if (saved == null) {
            valley.begin();
        } else {
            Save.load(valley, saved);
            seconds = saved.getFloat("seconds", 0f);
        }
        listen(context);
        if (SimDemo.run == null) {
            context.saves().setSuspendSave(() -> write(null));   // Android may end it while nobody looks
        }
        if (SimDemo.run != null) {
            pilot = new Pilot(this, SimDemo.run);
            pilot.begin();
        }
        context.renderer().materials().warmUp(world());
        String line = String.format(Locale.ROOT, "%s: ready after %.0f ms", map, (System.nanoTime() - begun) / 1e6);
        LOG.info(line);
        if (pilot != null) {
            SimDemo.out.accept(line);
        }
    }

    private void camera(EngineContext context) {
        camera = world().add(world().create(), new StrategyCamera());
        camera.bounds = new Rectangle(-valley.half + RIM, -valley.half + RIM, (valley.half - RIM) * 2f,
                (valley.half - RIM) * 2f);
        camera.fingerDrag = true;
        camera.dragAction = "drag";
        camera.zoom = touch ? 0.3f : 0.4f;
        camera.yaw = 180f;   // the houses have their doors along +Z
        Vector3 home = valley.start(1);
        camera.jumpTo(home.x, home.z);
        world().addSystem(new StrategyCameraSystem(world(), context.renderer().camera(), context.time(), input)
                .setGround(valley.ground::heightAt));
    }

    private void listen(EngineContext context) {
        context.events().on(SelectionChanged.class, e -> hud.changed());
        context.events().on(SpeedChanged.class, e -> {
            if (e.tooSlow()) {
                hud.say(strings.get("tooSlow"), true);
            }
        });
        context.events().on(BuildingFinished.class, e -> {
            if (seconds > 1f) {
                hud.say(strings.format("finished", strings.get(e.type())), false);
                context.audio().play("sound.done");
            }
        });
        context.events().on(Valley.Arrived.class, e -> {
            if (seconds > 1f) {
                hud.say(strings.format("arrived", world().name(e.entity())), false);
            }
        });
        context.events().on(ColonistLeft.class, e -> {
            hud.say(strings.format("left", e.name()), true);
            context.audio().play("sound.alarm", 0.6f, 1f, 0f);
        });
        context.events().on(Valley.SeasonBegan.class, e -> hud.say(strings.get("began." + e.season()), false));
        context.events().on(Valley.Judged.class, e -> {
            if (pilot == null) {
                context.audio().play(e.reached() ? "sound.won" : "sound.done");
                menus.goal(e.reached(), valley.everybody().size, valley.stock.get("meals"));
            }
        });
        context.events().on(HourBegan.class, e -> morning |= e.hour() == SAVES_AT);
    }

    // ---- Each frame ------------------------------------------------------------------------------------------------

    @Override
    protected void update(float delta) {
        ask(menus.open());
        context().time().setPaused(menus.open());
        hud.show(!menus.open());
        gestures.update();
        if (pilot != null) {
            pilot.update(context().time().unscaledDelta());
        }
        if (menus.open()) {
            camera.move.setZero();
            camera.turn = 0f;
            return;
        }
        seconds += context().time().unscaledDelta();
        speed.update();
        if (morning && pilot == null) {
            write(null);
        }
        morning = false;
        keys();
        if (placer.type() != null) {
            place();
        } else if (gestures.tapped(finger)) {
            input.pointerRay(ray);
            selection.click(ray, false, touch ? 0.5f : 0.1f);
        }
        hud.placing(placer.type() != null);
        hud.hint(hint());
        hud.update(context().time().unscaledDelta());
    }

    private void keys() {
        input.axis2("camera", axis);
        camera.move.set(axis);
        camera.turn = input.axis("swing");
        if (input.justPressed("pause")) {
            back();
        }
        if (input.justPressed("build")) {
            hud.open(Hud.Page.BUILD);
        }
        if (input.justPressed("work")) {
            hud.open(Hud.Page.WORK);
        }
        if (input.justPressed("turn")) {
            turn();
        }
        if (input.justPressed("home")) {
            Vector3 home = valley.start(1);
            camera.glideTo(home.x, home.z, 0.3f);
        }
        if (input.justPressed("still")) {
            speed.toggle();
        }
        for (int i = 1; i <= GameSpeed.FASTEST; i++) {
            if (input.justPressed("speed" + i)) {
                speed.set(i);
            }
        }
        if (input.justPressed("order") && placer.type() != null) {
            drop();
        }
    }

    /** Goes one step back, or to the pause. */
    private void back() {
        if (placer.type() != null) {
            drop();
        } else if (hud.page() != Hud.Page.NONE) {
            hud.open(Hud.Page.NONE);
        } else if (selection.size() > 0) {
            selection.clear();
        } else {
            pause();
        }
    }

    private String hint() {
        if (placer.type() == null) {
            return "";
        }
        BuildCheck c = placer.check();
        return c == null || c.ok() ? strings.format(touch ? "sayBuildTouch" : "sayBuild",
                strings.get(placer.type().name())) : hud.why(c.refusal(), c.missing());
    }

    // ---- The building in hand --------------------------------------------------------------------------------------

    /** With a mouse it follows the pointer; with fingers a tap puts it down and a second one builds it. */
    private void place() {
        BuildingType type = placer.type();
        boolean tapped = gestures.tapped(finger);
        boolean found = false;
        if (!touch || tapped) {
            input.pointerRay(ray);
            found = SelectionControls.groundUnder(ray, valley.ground::heightAt, at);
        }
        if (!found) {
            if (touch && !Float.isNaN(touched.x)) {
                placer.pointAt(touched.x, touched.y);
            }
            return;
        }
        float near = Math.max(type.width(0), type.depth(0)) / 2f + 0.5f;
        boolean again = Vector2.dst(at.x, at.z, touched.x, touched.y) < near;
        if (!touch || !again) {
            touched.set(at.x, at.z);
            placer.pointAt(at.x, at.z);
        }
        if (tapped && (!touch || again)) {
            BuildCheck check = placer.check();
            placer.press();
            some.clear();
            if (placer.release(some)) {
                context().audio().play("sound.order", 0.35f, 1f, 0f);
                touched.x = Float.NaN;
                if (!input.pressed("add")) {
                    drop();
                }
            } else if (check != null && !check.ok()) {
                hud.say(hud.why(check.refusal(), check.missing()), true);
                context().audio().play("sound.no", 0.5f, 1f, 0f);
            }
        }
    }

    @Override
    public void build(BuildingType type) {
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
        hud.open(Hud.Page.NONE);
    }

    // ---- The rest --------------------------------------------------------------------------------------------------

    @Override
    public void look(float x, float z, int entity) {
        camera.glideTo(x, z, 0.3f);
        if (entity != World.NONE && world().isAlive(entity)) {
            selection.set(entity);
        }
    }

    @Override
    public void pause() {
        menus.pause(0, () -> {
            write(done -> hud.say(strings.get(done.ok() ? "saved" : "notSaved"), !done.ok()));
        }, touch);
    }

    /** Into the slot that was chosen when the valley began. */
    void write(Consumer<SaveResult> done) {
        SaveData data = Save.save(valley).set("seconds", seconds);
        String about = strings.format("slot", strings.get("season." + valley.season()), valley.dayOfSeason(),
                valley.year(), valley.everybody().size);
        context().saves().saveLater(slot, new SlotMeta(map, seconds, about), data, done);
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
        context().saves().setSuspendSave(null);
        context().time().setPaused(false);
        context().time().setTimeScale(1f);
    }

    EngineContext engine() {
        return context();
    }

    World all() {
        return world();
    }

    Hud hud() {
        return hud;
    }

    Transform place(int e) {
        return world().get(e, Transform.class);
    }
}
