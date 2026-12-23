package dev.ember3d.demo.strategy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Damaged;

import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.Production;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.kit.strategy.UnitFighter;
import java.util.Locale;

/** Plays for nobody at the screen, and measures the frames meanwhile. */
final class Pilot {

    private static final String[] ARMY = {"swordsman", "archer", "swordsman", "rider"};
    private static final int MEASURE_AT = Integer.getInteger("measureAt", 420);   // seconds of the match
    private static final float FAST = 4f;
    private static final float MIDDLE = -17f;   // of the crowd, on this side of the river
    private static final int WANTED = 5;
    private static final float TOO_LONG = 400f;

    private final MatchScene scene;
    private final String run;
    private final Field field;
    private final IntArray some = new IntArray();
    private final Vector3 at = new Vector3();
    private FrameTimes times;
    private float seconds;
    private boolean measured;
    private float ended = -1f;
    // the crowd
    private final int side = Integer.getInteger("units", 200) / 2;
    private float refill;
    // the fingers
    private int step;
    private float wait = 1f;
    private float pressed = -1f;
    private int fingerX;
    private int fingerY;
    private int gatherers;
    private EntityRef barracks;
    private boolean hit;

    Pilot(MatchScene scene, String run) {
        this.scene = scene;
        this.run = run;
        field = scene.field;
    }

    void begin() {
        if (run.equals("crowd")) {
            scene.camera.zoom = 0.75f;
            scene.camera.jumpTo(MIDDLE, MIDDLE);
            times = new FrameTimes();
            for (int team = Field.ME; team <= Field.THEY; team++) {
                fill(team);
            }
        } else if (run.equals("match")) {
            field.play(Field.ME, 1f, 7L);
            scene.camera.zoom = 0.6f;
        } else {
            scene.engine().events().on(Damaged.class, e -> hit |= field.world.isAlive(e.target())
                    && field.world.get(e.target(), Team.class).id == Field.THEY
                    && field.world.isAlive(e.source()) && field.world.has(e.source(), Unit.class));
        }
    }

    /** Whether somebody can win here. */
    boolean judged() {
        return !run.equals("crowd");
    }

    void update(float delta) {
        seconds += delta;
        Time time = scene.engine().time();
        switch (run) {
            case "crowd" -> {
                refill -= delta;
                if (refill <= 0f) {
                    refill = 1f;
                    fill(Field.ME);
                    fill(Field.THEY);
                }
            }
            case "match" -> {
                if (times == null && !measured && seconds > MEASURE_AT) {
                    times = new FrameTimes();
                }
                time.setTimeScale(times != null || ended >= 0f ? 1f : FAST);
                look();
            }
            default -> fingers(time.unscaledDelta());
        }
        if (times != null && times.add(scene.engine().lastFrameWorkMillis())) {
            StrategyDemo.out.accept(times.window(run));
            StrategyDemo.out.accept(String.format(Locale.ROOT, "%d and %d units",
                    field.units(Field.ME, Unit.class, some).size, field.units(Field.THEY, Unit.class, some).size));
            StrategyDemo.out.accept(times.line(run));
            times = null;
            measured = true;
            if (run.equals("crowd")) {
                done();
            }
        }
        if (ended >= 0f) {
            ended += time.unscaledDelta();
            if (ended > 4f) {
                done();
            }
        }
    }

    void ended(boolean won, float after) {
        StrategyDemo.out.accept(String.format(Locale.ROOT, "%s: %s after %.0f s of the match", run,
                won ? "won" : "lost", after));
        ended = 0f;
    }

    private void done() {
        if (ended < 1000f) {
            ended = 1000f;
            StrategyDemo.out.accept("done");
            Gdx.app.exit();
        }
    }

    // ---- Two hundred at war ----------------------------------------------------------------------------------------

    private void fill(int team) {
        int have = field.units(team, UnitFighter.class, some).size;
        some.clear();
        for (int i = have; i < side; i++) {
            float x = 0f;
            float z = 0f;
            for (int tries = 0; tries < 30; tries++) {
                x = MIDDLE + MathUtils.random(-15f, 15f);
                z = MIDDLE + (team == Field.ME ? -1f : 1f) * MathUtils.random(2f, 11f);
                if (field.grid.isWalkable(field.grid.cellX(x), field.grid.cellZ(z))) {
                    break;
                }
            }
            int e = field.spawn(ARMY[i % ARMY.length], team, x, z);
            some.add(e);
        }
        if (some.notEmpty()) {   // those who come together go together
            field.orders.give(some, Order.at(Order.ATTACK_MOVE, MIDDLE, MIDDLE + (team == Field.ME ? 7f : -7f)), false);
        }
    }

    /** Where most of the fight is, or home. */
    private void look() {
        if (scene.camera.gliding() || seconds % 6f > 1f) {
            return;
        }
        field.units(Field.ME, UnitFighter.class, some);
        for (int i = 0; i < some.size; i++) {
            if (field.world.get(some.get(i), Unit.class).type.equals("swordsman")) {
                at.set(field.world.get(some.get(i), Transform.class).position);
                scene.camera.glideTo(at.x, at.z, 1f);
                return;
            }
        }
    }

    // ---- Fingers ---------------------------------------------------------------------------------------------------

    /** One finger that taps: buttons by their name, and places on the ground. */
    private void fingers(float delta) {
        InputProcessor to = Gdx.input.getInputProcessor();
        if (pressed >= 0f) {
            pressed += delta;
            if (pressed > 0.08f) {
                pressed = -1f;
                to.touchUp(fingerX, fingerY, 0, Buttons.LEFT);
                wait = 0.7f;
            }
            return;
        }
        wait -= delta;
        if (wait > 0f) {
            return;
        }
        if (seconds > TOO_LONG) {
            StrategyDemo.out.accept("build: stuck at step " + step);
            done();
            return;
        }
        wait = 0.4f;
        if (next()) {
            step++;
        }
    }

    private boolean next() {
        World world = field.world;
        int mine = barracks == null ? World.NONE : barracks.entity(world);
        switch (step) {
            case 0:   // three for wood, one after another
            case 2:
            case 4:
                return button("idle");
            case 1:
            case 3:
            case 5:
                gatherers++;
                return tap(node("wood"));
            case 6:
                return button("idle");
            case 7:
                return button("build");
            case 8:
                return button("barracks");
            case 9:
                return free() && tap(at);
            case 10:
                tap(at);   // the same place again
                return true;
            case 11:
                barracks = find("barracks");
                if (barracks == null) {
                    step = scene.placer.type() == null ? 6 : 9;   // not there: another place
                    return false;
                }
                StrategyDemo.out.accept("build: the site stands, " + gatherers + " gather");
                return true;
            case 12:
                return field.buildings.finished(mine) && tap(world.get(mine, Transform.class).position);
            case 13:
                if (world.get(mine, Production.class).size() + made() >= WANTED) {
                    return true;
                }
                if (field.stocks.of(Field.ME).has(field.types.unit("swordsman").price()) && !button("swordsman")) {
                    step = 12;   // something else is selected
                }
                return false;
            case 14:
                return made() >= WANTED;
            case 15:
                StrategyDemo.out.accept("build: five swordsmen after " + Math.round(seconds) + " s");
                return button("army");
            case 16:
                scene.engine().time().setTimeScale(1f);
                return button("attack");
            case 17:
                return map(world.get(field.start(Field.THEY), Transform.class).position);
            case 18:
                hit = false;   // fights at home before do not count
                return scene.armed() && middle();
            default:
                if (hit) {
                    StrategyDemo.out.accept("build: they attack after " + Math.round(seconds) + " s");
                    done();
                }
                return false;
        }
    }

    private int made() {
        int n = 0;
        field.units(Field.ME, Unit.class, some);
        for (int i = 0; i < some.size; i++) {
            n += field.world.get(some.get(i), Unit.class).type.equals("swordsman") ? 1 : 0;
        }
        return n;
    }

    private EntityRef find(String type) {
        some.clear();
        field.buildings.of(Field.ME, some);
        for (int i = 0; i < some.size; i++) {
            if (field.world.get(some.get(i), Building.class).type.equals(type)) {
                return field.world.ref(some.get(i));
            }
        }
        return null;
    }

    /** The nearest one that is on the screen and under no button; null for none. */
    private Vector3 node(String kind) {
        IntArray nodes = field.world.family(ResourceNode.class, Transform.class).entities();
        Vector3 best = null;
        for (int i = 0; i < nodes.size; i++) {
            Vector3 p = field.world.get(nodes.get(i), Transform.class).position;
            if (field.world.get(nodes.get(i), ResourceNode.class).kind.equals(kind) && onScreen(p)
                    && (best == null || p.dst2(scene.camera.focus) < best.dst2(scene.camera.focus))) {
                best = p;
            }
        }
        return best;
    }

    /** Writes a place for barracks. */
    private boolean free() {
        BuildingType type = field.types.building("barracks");
        for (int i = 0; i < 400; i++) {
            float x = scene.camera.focus.x + MathUtils.random(-9f, 9f);
            float z = scene.camera.focus.z + MathUtils.random(-9f, 9f);
            at.set(x, field.ground.heightAt(x, z), z);
            boolean ok = onScreen(at);
            for (int k = 0; k < 9 && ok; k++) {   // with room round it, as a finger is not exact
                ok = field.buildings.check(type, Math.round(x + field.half - 3f) + k % 3,
                        Math.round(z + field.half - 3f) + k / 3, 0, Field.ME).ok();
            }
            if (ok) {
                return true;
            }
        }
        return false;
    }

    private boolean onScreen(Vector3 place) {
        Vector3 p = scene.engine().renderer().camera().project(new Vector3(place).add(0f, 0.4f, 0f), 0f, 0f,
                Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        float x = p.x / Gdx.graphics.getWidth();
        float y = p.y / Gdx.graphics.getHeight();
        fingerX = Math.round(p.x);
        fingerY = Math.round(Gdx.graphics.getHeight() - p.y);
        return x > 0.2f && x < 0.6f && y > 0.2f && y < 0.85f;
    }

    private boolean tap(Vector3 place) {
        if (place == null) {
            return false;
        }
        onScreen(place);
        return down();
    }

    private boolean down() {
        Gdx.input.getInputProcessor().touchDown(fingerX, fingerY, 0, Buttons.LEFT);
        pressed = 0f;
        return true;
    }

    private boolean middle() {
        fingerX = Gdx.graphics.getWidth() / 2;
        fingerY = Gdx.graphics.getHeight() / 2;
        return down();
    }

    private boolean button(String name) {
        Actor actor = scene.screen().stage().getRoot().findActor(name);
        return actor != null && on(actor, actor.getWidth() / 2f, actor.getHeight() / 2f);
    }

    /** On the small map. */
    private boolean map(Vector3 place) {
        Actor actor = scene.screen().stage().getRoot().findActor("map");
        return on(actor, (field.half - place.x) / (2f * field.half) * actor.getWidth(),
                (place.z + field.half) / (2f * field.half) * actor.getHeight());
    }

    private boolean on(Actor actor, float x, float y) {
        Vector2 p = actor.localToStageCoordinates(new Vector2(x, y));
        scene.screen().stage().stageToScreenCoordinates(p);
        fingerX = Math.round(p.x);
        fingerY = Math.round(p.y);
        return down();
    }
}
