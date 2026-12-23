package dev.ember3d.demo.racing;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.app.Transition;
import dev.ember3d.audio.SoundEmitterSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.vehicle.Driver;
import dev.ember3d.kit.vehicle.LapDone;
import dev.ember3d.kit.vehicle.PlayerDriver;
import dev.ember3d.kit.vehicle.RaceFinished;
import dev.ember3d.kit.vehicle.RaceSystem;
import dev.ember3d.kit.vehicle.Racer;
import dev.ember3d.kit.vehicle.VehicleCamera;
import dev.ember3d.kit.vehicle.VehicleCameraSystem;
import dev.ember3d.physics.BodiesHit;
import dev.ember3d.render.GraphicsLevel;
import java.util.List;
import java.util.Locale;

/** A race, or drivers who race behind the menu. */
final class RaceScene extends Scene {

    private static final Log LOG = Log.get("demo");

    private static final float COUNTDOWN = 3f;
    private static final float RESULT_AFTER = 2.5f;
    private static final float LOOKS_AT = 9f;
    /** Metres below the track where a car is lost. */
    private static final float LOST = 6f;

    private Setup setup;
    /** Nobody plays: the menu is before it. */
    private final boolean menu;
    private Course course;
    private Records records;
    private Menus menus;
    private Hud hud;
    private VehicleCamera camera;
    private int player = World.NONE;
    private int counted;
    private float finished = -1f;
    private float looked;
    private boolean asked;
    private boolean leaving;
    private FrameTimes times;
    private boolean measured;
    private final Vector3 at = new Vector3();

    /** @param setup null: as chosen last */
    RaceScene(Setup setup, boolean menu) {
        this.setup = setup;
        this.menu = menu;
    }

    @Override
    protected void enter(EngineContext context) {
        final long begun = System.nanoTime();
        context.time().setPaused(false);
        settle(context);
        records = new Records(context.saves().settings());
        if (setup == null) {
            setup = records.chosen(context.input().touchControlsActive());
        }
        course = new Course(world(), context.assets(), context.prefabs(), context.events(), context.input(),
                setup.map());
        context.renderer().environment().show(course.level.environment());
        cars(context);
        world().addSystem(new CarNoise(world(), context.particles(), context.renderer().camera().position,
                menu ? 0.35f : 1f));
        world().addSystem(new SoundEmitterSystem(world(), context.audio()));
        context.audio().setDefaultDistances(7f, 60f);
        context.audio().listenFromCamera();
        camera = world().add(world().create(), new VehicleCamera());
        camera.target = world().ref(player);
        camera.probeMask = ~(1 << Course.CAR_LAYER);
        world().addSystem(new VehicleCameraSystem(world(), context.renderer().camera(), context.time(),
                new PhysicsCameraProbe(course.physics)));
        context.events().on(LapDone.class, this::lap);
        context.events().on(RaceFinished.class, this::finish);
        context.events().on(BodiesHit.class, this::bump);
        menus = new Menus(context, ui(), records, setup, this::go);
        if (menu) {
            menus.title(0);
        } else {
            List<String> keys = context.input().actionInputs("reset");
            hud = new Hud(world(), ui(), course, context.strings(), player, setup.laps(),
                    context.input().touchControlsActive() ? "Reset" : keys.isEmpty() ? "-" : keys.get(0));
        }
        course.physics.makeBodies();
        course.race.start(menu ? 99 : setup.laps(), menu ? 0.5f : COUNTDOWN);
        counted = (int) COUNTDOWN + 1;
        context.renderer().materials().warmUp(world());
        String line = String.format(Locale.ROOT, "%s: ready after %.0f ms", setup.map(),
                (System.nanoTime() - begun) / 1e6);
        LOG.info(line);
        if (RacingDemo.run != null) {
            RacingDemo.out.accept(line);
            times = new FrameTimes();
        }
        view();
    }

    /** What the player chose before. */
    private static void settle(EngineContext context) {
        String level = context.saves().settings().getString(Menus.QUALITY, "");
        for (GraphicsLevel each : GraphicsLevel.values()) {
            if (each.name().equals(level)) {
                context.renderer().setGraphicsLevel(each);
            }
        }
    }

    /** Five drivers, and the player behind them. */
    private void cars(EngineContext context) {
        for (int i = 0; i < Course.CARS; i++) {
            boolean mine = i == Course.PLAYER_COLOUR;
            int car = course.add(context.prefabs(), mine ? setup.car() : i % 3, mine ? Course.CARS - 1 : i - 1);
            if (mine) {
                player = car;
            }
            if (mine && !menu && RacingDemo.run == null) {
                PlayerDriver p = world().add(car, new PlayerDriver());
                p.steerAxis = "steer";
                p.autoGas = setup.autoGas();
            } else {
                course.drive(car, mine ? 0.85f : setup.driven() + (i - 3) * 0.05f);
            }
        }
    }

    /** For pictures of a dev run: {@code -Dview=COCKPIT}. */
    private void view() {
        String view = System.getProperty("view");
        if (view != null) {
            camera.view = VehicleCamera.View.valueOf(view);
        }
    }

    // ---- What happens --------------------------------------------------------------------------------------------

    private void lap(LapDone e) {
        if (e.car() != player || menu || RacingDemo.run != null) {
            return;
        }
        float seconds = e.time();
        if (records.lap(setup.map(), seconds)) {
            context().saveSettings();
            hud.say(context().strings().format("newbest", Hud.time(seconds)));
        } else {
            hud.say(context().strings().format("last", Hud.time(seconds)));
        }
    }

    private void finish(RaceFinished e) {
        if (RacingDemo.run != null) {
            RacingDemo.out.accept(String.format(Locale.ROOT, "%s: %d. car %s after %.2f s, best lap %.2f s", setup.map(),
                    e.place(), Course.COLOURS[course.cars.indexOf(e.car())], e.time(), course.racer(e.car()).bestLap));
        }
        if (e.car() == player && !menu) {
            finished = 0f;
            world().remove(player, PlayerDriver.class);
            if (world().get(player, Driver.class) == null) {
                course.drive(player, 0.3f);       // it rolls on by itself
            }
        }
    }

    private void bump(BodiesHit e) {
        float loud = Math.min(1f, (e.speed() - 2f) / 10f);
        if (loud <= 0f) {
            return;
        }
        context().audio().playAt("sound.bump", e.x(), e.y(), e.z(), loud * (menu ? 0.3f : 1f), 1.2f - 0.4f * loud);
        if (e.a() == player || e.b() == player) {
            camera.shake = Math.max(camera.shake, loud);
        }
    }

    private void go(Setup next) {
        if (leaving) {
            return;
        }
        leaving = true;
        menus.close();
        context().scenes().replace(next == null ? new RaceScene(null, true) : new RaceScene(next, false),
                Transition.fade(0.3f));
    }

    // ---- Each frame ----------------------------------------------------------------------------------------------

    @Override
    protected void update(float delta) {
        lost();
        if (menu) {
            look(delta);
            ask(true);
            return;
        }
        Input input = context().input();
        if (!menus.open() && !leaving) {
            if (finished < 0f && input.justPressed("pause")) {
                menus.pause(0);
            } else if (input.justPressed("view")) {
                VehicleCamera.View[] all = VehicleCamera.View.values();
                camera.view = all[(camera.view.ordinal() + 1) % all.length];
            } else if (finished < 0f && input.justPressed("reset")
                    && course.race.state() == RaceSystem.State.RUNNING) {
                course.race.putBack(player);
            }
        }
        camera.back = finished < 0f && input.pressed("back");
        count();
        if (finished >= 0f) {
            float before = finished;
            finished += context().time().unscaledDelta();
            if (before < RESULT_AFTER && finished >= RESULT_AFTER) {
                camera.view = VehicleCamera.View.CHASE;
                menus.result(course, player);
            }
        }
        boolean paused = menus.open() && finished < 0f;
        context().time().setPaused(paused);
        ask(menus.open());
        hud.show(!menus.open());
        hud.update(delta);
        if (times != null) {
            measure();
        }
    }

    private void count() {
        if (course.race.state() == RaceSystem.State.COUNTDOWN) {
            int left = (int) Math.ceil(course.race.countdown());
            if (left < counted) {
                counted = left;
                context().audio().play("sound.beep", 0.6f, 1f, 0f);
            }
        } else if (counted > 0) {
            counted = 0;
            context().audio().play("sound.go", 0.7f, 1f, 0f);
        }
    }

    /** Whoever fell off the world. */
    private void lost() {
        for (int i = 0; i < course.cars.size; i++) {
            int car = course.cars.get(i);
            Racer r = course.racer(car);
            course.track.at(r.distance, 0f, at);
            if (world().get(car, Transform.class).position.y < at.y - LOST) {
                course.race.putBack(car);
            }
        }
    }

    /** Behind the menu it looks at one car after another. */
    private void look(float delta) {
        looked += delta;
        if (looked > LOOKS_AT) {
            looked = 0f;
            int next = (course.cars.indexOf(camera.target.entity(world())) + 1) % course.cars.size;
            camera.target = world().ref(course.cars.get(next));
        }
    }

    /** Menus have the keys to themselves. */
    private void ask(boolean open) {
        if (asked != open) {
            asked = open;
            if (open) {
                context().input().pushContext("ui");
            } else {
                context().input().popContext();
            }
        }
    }

    private void measure() {
        boolean enough = times.add(context().lastFrameWorkMillis());
        if (enough && !measured) {
            measured = true;
            RacingDemo.out.accept(times.window(RacingDemo.run));
            RacingDemo.out.accept(times.line(RacingDemo.run));
        }
        if (measured && ("crowd".equals(RacingDemo.run) || finished > RESULT_AFTER + 3f)) {
            RacingDemo.out.accept("done");
            times = null;
            Gdx.app.exit();
        }
    }

    @Override
    protected void exit() {
        ask(false);
        context().time().setPaused(false);
        if (course != null) {
            course.dispose();
        }
    }
}
