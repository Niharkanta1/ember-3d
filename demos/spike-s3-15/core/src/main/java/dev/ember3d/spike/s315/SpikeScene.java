package dev.ember3d.spike.s315;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;
import dev.ember3d.ecs.Transform;
import dev.ember3d.terrain.TerrainPlantSystem;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Map;

/** Spike S3-15 (throwaway): drives over a land that is loaded round the player, and tells what it costs. */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    private static final float SPEED = 25f;
    private static final float SETTLE = 3f;

    private final FloatArray work = new FloatArray();
    private final FloatArray frames = new FloatArray();
    private final FloatArray streaming = new FloatArray();
    private final Vector3 player = new Vector3();
    private final Vector3 target = new Vector3();
    private Land land;
    private Pieces pieces;
    private Physics physics;
    private String kind;
    private float time;
    private long begun;
    private long windowFrom;
    private int ball;
    private int most;
    private int gaps;
    private int calls;
    private long before;
    private boolean told;
    private int shot;
    private int laps;
    private float lowest = 9f;
    private final IntArray stack = new IntArray();
    private int settled;
    private float moved;
    private final Vector3[] rest = new Vector3[5];

    @Override
    protected void enter(EngineContext context) {
        String[] run = SpikeDemo.run.split("-");
        kind = run[0];
        context.renderer().environment().show("env.hills");
        context.renderer().camera().far = 1200f;
        context.renderer().camera().fieldOfView = 60f;
        context.renderer().graphics().instancedShadows = true;
        context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());
        say("run " + SpikeDemo.run + ", level " + context.renderer().graphicsLevel() + ", budget " + SpikeDemo.budget
                + " ms, reach " + SpikeDemo.reach + " m");
        ui().stage().addActor(new Actor() {   // drawn last
            @Override
            public void draw(Batch batch, float parentAlpha) {
                batch.flush();
                if (begun != 0L && time > SETTLE && !told) {
                    work.add((System.nanoTime() - begun) / 1e6f);
                    calls = Math.max(calls, context().renderer().renderCallsLastFrame());
                }
                if (!SpikeDemo.shots.isEmpty() && time > SETTLE + shot * 1.5f && shot < 8) {
                    picture(SpikeDemo.run + "-" + shot++);
                }
            }
        });
        physics = new Physics(world(), context.assets(), context.events());
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(new TerrainPlantSystem(world(), context.renderer()));
        try {
            if (kind.equals("tremble")) {
                land = new Land(1024, 128);
                tremble(Float.parseFloat(run[1]));
                return;
            }
            land = new Land(kind.equals("read") ? 1024 : Integer.parseInt(run[1]),
                    kind.equals("far") ? 128 : Integer.parseInt(run[kind.equals("read") ? 1 : 2]));
            say(String.format(Locale.ROOT, "files made in %.0f ms, %.1f MB", land.make(), land.bytes() / 1e6));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        boolean bare = SpikeDemo.run.endsWith("bare");
        int step = kind.equals("far") ? Integer.parseInt(run[2]) : run.length > 3 && !run[3].equals("bare")
                ? Integer.parseInt(run[3]) : 16;
        long t = System.nanoTime();
        FarView far = kind.equals("read") ? null : new FarView(world(), context.assets(), land, step);
        if (far != null) {
            say(String.format(Locale.ROOT, "far view: a point every %d m, %d vertices, made in %.0f ms", step,
                    far.vertices, (System.nanoTime() - t) / 1e6));
        }
        pieces = new Pieces(context, world(), land, far, !bare);
        player.set(land.corner + 110f, 0f, 13f);
        player.y = Land.height(player.x, player.z) + 1f;
        t = System.nanoTime();
        long gc = memory();
        do {
            pieces.update(player.x, player.z, 1f, 0f, SpikeDemo.reach, Long.MAX_VALUE);
            Thread.yield();
        } while (pieces.waiting() > 0);
        physics.makeBodies();
        say(String.format(Locale.ROOT, "first %d pieces in %.0f ms, memory %+.1f MB, %.1f MB in all",
                pieces.loaded.size(), (System.nanoTime() - t) / 1e6, (memory() - gc) / 1e6, memory() / 1e6));
        costs();
        pieces.costs.clear();
        if (kind.equals("read")) {
            end();
            return;
        }
        if (kind.equals("drive")) {
            ball = world().create();
            Transform at = new Transform();
            at.teleport(player.x, player.y, player.z);
            world().add(ball, at);
            RigidBody body = new RigidBody();
            body.type = RigidBody.Type.DYNAMIC;
            body.shape = RigidBody.Shape.SPHERE;
            body.radius = 0.5f;
            body.fast = true;
            world().add(ball, body);
        }
        context.renderer().materials().warmUp(world());
    }

    private void say(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
    }

    private static long memory() {
        return SpikeDemo.nativeBytes.getAsLong();
    }

    private void costs() {
        for (Map.Entry<String, float[]> c : pieces.costs.entrySet()) {
            float[] v = c.getValue();
            say(String.format(Locale.ROOT, "  %s: %.0f times, %.2f ms each, longest %.2f ms, %.0f ms in all",
                    c.getKey(), v[0], v[1] / v[0], v[2], v[1]));
        }
    }

    private void end() {
        told = true;
        say("done");
        if (Gdx.app.getType() == com.badlogic.gdx.Application.ApplicationType.Desktop) {
            Gdx.app.exit();
        }
    }

    @Override
    protected void update(float delta) {
        begun = System.nanoTime();
        time += delta;
        if (told) {
            return;
        }
        if (kind.equals("memory")) {
            hour();
            return;
        }
        if (kind.equals("tremble")) {
            still();
            return;
        }
        if (time > SETTLE) {
            if (windowFrom == 0L) {
                windowFrom = begun;
            } else {
                frames.add((begun - before) / 1e6f);
            }
        }
        before = begun;
        if (kind.equals("drive")) {
            player.set(world().get(ball, Transform.class).position);
            Vector3 v = physics.getVelocity(ball, target);
            if (time > 1f) {
                physics.setVelocity(ball, SPEED, v.y, (13f - player.z) * 0.5f);
            }
        } else {
            player.x += SPEED * delta;
            player.y = Land.height(player.x, player.z) + 1f;
        }
        lowest = Math.min(lowest, player.y - Land.height(player.x, player.z));
        pieces.update(player.x, player.z, 1f, 0f, SpikeDemo.reach, begun + (long) (SpikeDemo.budget * 1e6f));
        if (time > SETTLE) {
            streaming.add((System.nanoTime() - begun) / 1e6f);
        }
        gaps += pieces.isReady(player.x, player.z) ? 0 : 1;
        most = Math.max(most, pieces.loaded.size());
        look(player.x, Math.max(player.y, Land.height(player.x, player.z)), player.z);
        if (time > SETTLE + SpikeDemo.seconds) {
            say("window " + SpikeDemo.run + " " + windowFrom + " " + begun);
            say(String.format(Locale.ROOT, "%s: median %.1f ms, 99%% below %.1f ms, longest %.1f ms; own work median "
                    + "%.1f ms, 99%% below %.1f ms, longest %.1f ms; streaming 99%% below %.1f ms, longest %.1f ms",
                    SpikeDemo.run, part(frames, 0.5f), part(frames, 0.99f), part(frames, 1f), part(work, 0.5f),
                    part(work, 0.99f), part(work, 1f), part(streaming, 0.99f), part(streaming, 1f)));
            say(String.format(Locale.ROOT, "%d pieces made, %d dropped, %d at most, %d frames over ground not there, "
                    + "%.2f m below at worst, %d draw calls, memory %.1f MB, own work over 16.6 ms: %d of %d",
                    pieces.made, pieces.dropped, most, gaps, lowest - 0.5f, calls, memory() / 1e6, over(16.6f),
                    work.size));
            costs();
            end();
        }
    }

    private void look(float x, float y, float z) {
        PerspectiveCamera camera = context().renderer().camera();
        camera.up.set(Vector3.Y);
        camera.position.set(x - 7f, Math.max(y + 3f, Land.height(x - 7f, z) + 2f), z);
        camera.lookAt(target.set(x + 20f, y, z + 4f));
    }

    private int over(float millis) {
        int n = 0;
        for (int i = 0; i < work.size; i++) {
            n += work.get(i) > millis ? 1 : 0;
        }
        return n;
    }

    // ---- An hour ----

    /** Drives 90 km to and fro at 8 m a frame at the least, waiting for the pieces. */
    private void hour() {
        if (laps % 100 == 0 && pieces.waiting() == 0 && laps < 10_000) {
            if (laps % 2000 == 0) {
                System.gc();
                Runtime r = Runtime.getRuntime();
                say(String.format(Locale.ROOT, "after %.0f km: %d pieces loaded, %d made, memory %.1f MB (Java %.1f), "
                        + "%d bodies", laps * 9f / 1000f, pieces.loaded.size(), pieces.made, memory() / 1e6,
                        (r.totalMemory() - r.freeMemory()) / 1e6, physics.bodyCount()));
            }
        }
        long until = System.nanoTime() + 100_000_000L;
        while (System.nanoTime() < until && laps < 10_000) {
            laps++;
            float span = land.size - 220f;
            float along = laps * 9f % (2f * span);
            player.x = land.corner + 110f + (along > span ? 2f * span - along : along);
            player.z = (float) Math.sin(laps * 0.004) * span * 0.45f;
            player.y = Land.height(player.x, player.z);
            pieces.update(player.x, player.z, 0f, 0f, SpikeDemo.reach, System.nanoTime() + 30_000_000L);
            if (laps % 2000 == 0) {
                do {
                    pieces.update(player.x, player.z, 0f, 0f, SpikeDemo.reach, Long.MAX_VALUE);
                } while (pieces.waiting() > 0);
                break;
            }
        }
        look(player.x, player.y, player.z);
        if (laps >= 10_000) {
            pieces.update(player.x, player.z, 0f, 0f, SpikeDemo.reach, Long.MAX_VALUE);
            say(String.format(Locale.ROOT, "after %.0f km: %d pieces loaded, %d made, %d dropped, memory %.1f MB",
                    laps * 9f / 1000f, pieces.loaded.size(), pieces.made, pieces.dropped, memory() / 1e6));
            costs();
            end();
        }
    }

    // ---- Far from the origin ----

    /** A stack of boxes on a floor, and a tree, at (far, 0, far). */
    private void tremble(float far) {
        player.set(far, 0f, far);
        for (int i = 0; i < 6; i++) {
            int e = world().create();
            Transform t = new Transform();
            t.teleport(far + (i == 5 ? 0f : i * 0.05f), i == 5 ? -0.5f : 0.5f + i, far);
            RigidBody b = new RigidBody();
            if (i == 5) {
                b.halfExtents.set(20f, 0.5f, 20f);
            } else {
                b.type = RigidBody.Type.DYNAMIC;
                t.scale.set(1.2f, 1.1f, 1.2f);
                Model m = new Model("model.barrel");
                m.material = "material.tiles";
                world().add(e, m);
                stack.add(e);
                b.halfExtents.set(0.5f, 0.5f, 0.5f);
            }
            world().add(e, t);
            world().add(e, b);
        }
        int e = world().create();
        Transform t = new Transform();
        t.teleport(far + 3f, 0f, far - 2f);
        world().add(e, t);
        world().add(e, new Model("model.tree-broadleaf"));
        PerspectiveCamera camera = context().renderer().camera();
        camera.up.set(Vector3.Y);
        camera.position.set(far + 1f, 3.5f, far + 9f);
        camera.lookAt(target.set(far + 1f, 2f, far));
    }

    private void still() {
        if (time > 4f) {
            for (int i = 0; i < stack.size; i++) {
                Vector3 at = world().get(stack.get(i), Transform.class).position;
                if (settled == 0) {
                    rest[i] = new Vector3(at);
                } else {
                    moved = Math.max(moved, rest[i].dst(at));
                }
            }
            settled++;
        }
        PerspectiveCamera camera = context().renderer().camera();   // slowly round, for the pictures
        float slow = 1f + 0.05f * time;
        camera.position.set(player.x + slow, 3.5f, player.z + 9f);
        camera.lookAt(target.set(player.x + slow, 2f, player.z));
        if (time > 12f) {
            say(String.format(Locale.ROOT, "%s: the stack moved %.5f m in %d frames, top at %.4f", SpikeDemo.run,
                    moved, settled, world().get(stack.get(4), Transform.class).position.y));
            end();
        }
    }

    private static float part(FloatArray values, float part) {
        FloatArray sorted = new FloatArray(values);
        sorted.sort();
        return sorted.size == 0 ? -1f : sorted.get(Math.min(sorted.size - 1, (int) (sorted.size * part)));
    }

    private void picture(String name) {
        int w = Gdx.graphics.getBackBufferWidth();
        int h = Gdx.graphics.getBackBufferHeight();
        Pixmap p = Pixmap.createFromFrameBuffer(0, 0, w, h);
        ByteBuffer b = p.getPixels();
        for (int i = 3; i < b.limit(); i += 4) {
            b.put(i, (byte) 255);
        }
        PixmapIO.writePNG(Gdx.files.absolute(SpikeDemo.shots + "/" + name + ".png"), p, 6, true);
        p.dispose();
    }

    @Override
    protected void exit() {
        if (pieces != null) {
            pieces.dispose();
        }
        physics.dispose();
    }
}
