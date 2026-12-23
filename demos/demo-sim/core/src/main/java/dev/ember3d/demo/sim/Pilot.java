package dev.ember3d.demo.sim;

import com.badlogic.gdx.Gdx;
import dev.ember3d.kit.strategy.BuildingType;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Plays for a person: a full village to measure, or the first season. */
final class Pilot {

    private static final String[] VILLAGE = {"house", "15", "field", "14", "store", "3", "kitchen", "4", "workshop",
        "2", "woodcutter", "4", "quarry", "2", "well", "2", "inn", "2", "lantern", "12"};
    /** Seconds into the measured time when it is saved. */
    private static final float SAVES_AFTER = 15f;
    private static final float MEASURE_AT = 240f;

    private final ValleyScene scene;
    private final Valley valley;
    private final Steward steward;
    private final String run;
    private FrameTimes times;
    private float seconds;
    private boolean written;
    private boolean done;
    private int wanted;
    private int step;

    Pilot(ValleyScene scene, String run) {
        this.scene = scene;
        this.run = run;
        valley = scene.valley;
        steward = new Steward(valley);
    }

    void begin() {
        if (run.equals("season")) {
            scene.speed.set(3);
            wanted = 3;
            valley.events.on(Valley.SeasonBegan.class, e -> end());
            return;
        }
        int buildings = 0;
        for (int i = 0; i < VILLAGE.length; i += 2) {
            int wanted = Integer.parseInt(VILLAGE[i + 1]);
            BuildingType type = valley.types.building(VILLAGE[i]);
            for (String good : valley.types.resources()) {
                valley.stock.set(good, 200);   // the place is asked for as if it had to be paid
            }
            for (int have = steward.all(VILLAGE[i]); have < wanted; have++) {
                long cell = steward.place(type);
                if (cell >= 0) {
                    valley.buildings.place(type, (int) (cell >> 32), (int) cell, 0, Valley.ME);
                }
            }
            buildings += steward.all(VILLAGE[i]);
        }
        valley.guests(Valley.MOST_PEOPLE - valley.everybody().size);
        for (int i = 0; i < valley.everybody().size; i++) {   // not all of them on the road
            var at = scene.place(valley.everybody().get(i)).position;
            float x = valley.start(1).x + (i % 10 - 4.5f) * 0.9f;
            float z = valley.start(1).z + (i / 10 - 2f) * 0.6f;
            scene.place(valley.everybody().get(i)).teleport(x, at.y, z);
        }
        scene.camera.zoom = 0.45f;
        scene.camera.screenEdge = false;   // whoever watches may move the mouse
        wanted = run.equals("speed") ? 3 : 1;
        scene.speed.set(wanted);
        SimDemo.out.accept(String.format(Locale.ROOT, "%d people and %d buildings", valley.everybody().size,
                buildings));
        times = new FrameTimes();
    }

    void update(float delta) {
        seconds += delta;
        if (seconds > 5f && scene.speed.speed() != wanted && !done) {
            SimDemo.out.accept("the speed fell to " + scene.speed.speed() + " after " + Math.round(seconds) + " s");
            wanted = scene.speed.speed();
        }
        if (run.equals("look")) {
            look();
        }
        if (run.equals("season")) {
            steward.update();
            if (times == null && !written && seconds > MEASURE_AT) {
                times = new FrameTimes();
            }
        }
        if (times != null && !written && seconds > SAVES_AFTER + (run.equals("season") ? MEASURE_AT : 0f)) {
            written = true;
            long before = System.nanoTime();
            scene.write(done -> SimDemo.out.accept(String.format(Locale.ROOT, "saved: %s, written after %.1f ms",
                    done.ok(), (System.nanoTime() - before) / 1e6)));
            SimDemo.out.accept(String.format(Locale.ROOT, "gathered in %.1f ms",
                    (System.nanoTime() - before) / 1e6));
        }
        if (times != null && times.add(scene.engine().lastFrameWorkMillis())) {
            SimDemo.out.accept(times.window(run));
            SimDemo.out.accept(times.line(run));
            times = null;
            if (!run.equals("season") && !run.equals("look")) {
                end();
            }
        }
    }

    /** One thing after the other for pictures, five seconds each. */
    private void look() {
        int now = (int) (seconds / 5f);
        if (now == step) {
            return;
        }
        step = now;
        switch (now) {
            case 1 -> scene.hud().open(Hud.Page.BUILD);
            case 2 -> scene.hud().open(Hud.Page.WORK);
            case 3 -> {
                int e = valley.everybody().get(0);
                scene.look(scene.place(e).position.x, scene.place(e).position.z, e);
            }
            case 4 -> scene.build(valley.types.building("inn"));
            case 5 -> {
                scene.drop();
                valley.clock.set(1, 22f);
            }
            case 6 -> valley.clock.set(14, 10f);   // autumn
            case 7 -> valley.clock.set(20, 10f);   // winter
            case 8 -> scene.pause();
            case 9 -> end();
            default -> { }
        }
    }

    private void end() {
        if (!done) {
            done = true;
            SimDemo.out.accept(String.format(Locale.ROOT, "%s: day %d, %d people, %d beds, %d meals, speed %d", run,
                    valley.clock.day(), valley.everybody().size, valley.beds(), valley.stock.get("meals"),
                    scene.speed.speed()));
            SimDemo.out.accept("a save has "
                    + Save.save(valley).toJson().getBytes(StandardCharsets.UTF_8).length + " bytes");
            SimDemo.out.accept("done");
            Gdx.app.exit();
        }
    }
}
