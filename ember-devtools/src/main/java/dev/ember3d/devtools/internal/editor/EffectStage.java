package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.Beam;
import dev.ember3d.particles.BladeTrail;
import dev.ember3d.particles.EffectPreview;
import dev.ember3d.particles.Particles;
import dev.ember3d.particles.Trail;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.Renderer;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Where the open effect or trail plays (F3-122): the ground, a wall and a figure, or a map; what carries it, how it
 * moves, and its own time. The game's particles draw it, so it looks as in the game.
 */
final class EffectStage {

    /** How the source moves. */
    enum Motion {
        STAND("stands"), CIRCLE("circles"), FLY("flies past"), SWING("swings");

        final String title;

        Motion(String title) {
            this.title = title;
        }
    }

    /** What a trail file is shown on. */
    enum As { TRAIL, BLADE, BEAM }

    static final float[] SPEEDS = {0.1f, 0.25f, 0.5f, 1f, 2f};
    private static final float STEP = 1f / 60f;
    private static final float PAUSE = 0.5f;          // before an effect that is over begins again
    private static final float SWING_EVERY = 1f;
    private static final float SWING_LASTS = 0.18f;

    /** Moves what carries the effect in fixed steps; one for all effects of an editor's world. */
    static final class Mover extends EntitySystem {

        private final Supplier<EffectStage> stage;

        Mover(World world, Supplier<EffectStage> stage) {
            super(Phase.FIXED, world.family(Transform.class));
            this.stage = stage;
        }

        @Override
        protected void begin() {
            EffectStage its = stage.get();
            if (its != null && its.world == world()) {
                its.move(STEP);
            }
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    Motion motion = Motion.STAND;
    As as;
    float height;
    float speed = 1f;
    boolean playing = true;
    boolean loop = true;
    boolean wall;
    boolean figure = true;
    boolean dark = true;
    /** The map around it, or null for the ground alone. */
    String map;
    int seed = 1;
    String problem;

    private final String id;
    private final boolean trail;
    private final Assets assets;
    private final Particles particles;
    private final Renderer renderer;
    private final JsonValue unsavedMap;
    private World world;
    private int carrier = World.NONE;
    private int handle;
    private double carried;      // seconds that what carries it has moved
    private float shown;         // seconds since the effect began
    private float over;
    private int step;            // of the seed: a loop looks different each time
    private final Vector3 centre = new Vector3();
    private final Vector3 position = new Vector3();
    private final Quaternion turn = new Quaternion();
    private boolean isDark;
    private String environmentBefore;
    private final Color clearBefore = new Color();
    private float ambientBefore;
    private boolean sunBefore;

    EffectStage(String id, JsonValue trail, Assets assets, Particles particles, Renderer renderer,
            JsonValue unsavedMap) {
        this.id = id;
        this.trail = trail != null;
        this.assets = assets;
        this.particles = particles;
        this.renderer = renderer;
        this.unsavedMap = unsavedMap;
        as = trail == null ? null : trail.getFloat("jagged", 0f) > 0f ? As.BEAM : As.TRAIL;
        if (as == As.TRAIL) {
            motion = Motion.CIRCLE;
        }
        height = trail == null ? 0f : 1f;
    }

    // ---- what is there ----

    /** Makes everything; the effect begins anew. */
    IntArray show(World world, PrefabLibrary prefabs, Vector3 focus) {
        this.world = world;
        stop();
        IntArray out = new IntArray();
        centre.setZero();
        if (map != null) {
            try {
                LevelLoader loader = new LevelLoader(assets, prefabs).setStrict(false);
                Level level = unsavedMap == null ? loader.load(world, map) : loader.loadData(world, map, unsavedMap);
                out.addAll(level.entities());
                centre.set(focus);
            } catch (RuntimeException e) {
                problem = map + " cannot be shown: " + e.getMessage();
                map = null;
            }
        }
        light(dark && map == null);
        if (map == null) {
            ground(out);
        }
        carrier = world.create();
        world.setName(carrier, id);
        world.add(carrier, new Transform());
        out.add(carrier);
        carried = 0.0;
        place(0.0, true);
        if (trail) {
            carry();
        }
        return out;
    }

    private void ground(IntArray out) {
        if (!assets.contains(MaterialEditor.BALL)) {
            assets.createModel(MaterialEditor.BALL, MaterialEditor.ball(48, 24));
            assets.createModel(MaterialEditor.CUBE, MaterialEditor.cube());
        }
        thing(out, "editor.floor", MaterialEditor.CUBE, 0f, -0.2f, 0f, 24f, 0.2f, 24f, 0.75f);
        if (wall) {
            thing(out, "editor.wall", MaterialEditor.CUBE, 0f, 0f, -WALL - 0.1f, 6f, 3f, 0.2f, 0.6f);
        }
        if (figure) {   // as tall as a person
            thing(out, "editor.figure", MaterialEditor.CUBE, 2f, 0f, -0.6f, 0.4f, 1.45f, 0.25f, 0.5f);
            thing(out, "editor.head", MaterialEditor.BALL, 2f, 1.5f, -0.6f, 0.26f, 0.3f, 0.26f, 0.5f);
        }
    }

    private static final float WALL = 1.5f;
    private final Set<String> walls = new HashSet<>();

    /** The wall here stands for whatever the game gives these names to; the floor is there for all. */
    void walls(Set<String> names) {
        if (!walls.equals(names)) {
            walls.stream().filter(name -> !names.contains(name)).forEach(name -> particles.collideWith(name, null));
            names.forEach(name -> particles.collideWith(name, this::hit));
            walls.clear();
            walls.addAll(names);
        }
    }

    private boolean hit(Vector3 from, Vector3 to, Vector3 point, Vector3 normal) {
        if (wall && map == null && from.z >= -WALL && to.z < -WALL && to.y < 3f && Math.abs(to.x) < 3f) {
            point.set(from).lerp(to, (from.z + WALL) / (from.z - to.z));
            normal.set(Vector3.Z);
            return true;
        }
        if (map == null && from.y >= 0f && to.y < 0f) {
            point.set(from).lerp(to, from.y / (from.y - to.y));
            normal.set(Vector3.Y);
            return true;
        }
        return false;
    }

    private void thing(IntArray out, String name, String model, float x, float y, float z, float width, float height,
            float depth, float grey) {
        int entity = world.create();
        world.setName(entity, name);
        Transform t = world.add(entity, new Transform());
        t.scale.set(width, height, depth);
        t.teleport(x, y, z);
        Model m = world.add(entity, new Model(model));
        m.flash.set(0.12f, 0.13f, 0.15f, grey);
        out.add(entity);
    }

    private void light(boolean dim) {
        if (dim == isDark) {
            return;
        }
        Lighting lighting = renderer.lighting();
        isDark = dim;
        if (dim) {
            environmentBefore = renderer.environment().current();
            renderer.environment().show(null);
            renderer.getClearColor(clearBefore);
            ambientBefore = lighting.ambientIntensity;
            sunBefore = lighting.defaultSun;
            renderer.setClearColor(0.035f, 0.04f, 0.055f, 1f);
            lighting.ambientIntensity = 0.35f;
            lighting.defaultSun = false;
        } else {
            lighting.ambientIntensity = ambientBefore;
            lighting.defaultSun = sunBefore;
            renderer.setClearColor(clearBefore.r, clearBefore.g, clearBefore.b, clearBefore.a);
            renderer.environment().show(environmentBefore);
        }
    }

    void leave() {
        stop();
        walls(Set.of());
        light(false);
        particles.preview().pace(1f);
    }

    private void stop() {
        if (handle != 0) {
            particles.remove(handle);
            handle = 0;
        }
    }

    /** Puts the trail, blade or beam onto what carries it. */
    void carry() {
        world.remove(carrier, Trail.class);
        world.remove(carrier, BladeTrail.class);
        world.remove(carrier, Beam.class);
        switch (as) {
            case TRAIL -> world.add(carrier, new Trail()).style = id;
            case BLADE -> {
                BladeTrail blade = world.add(carrier, new BladeTrail());
                blade.style = id;
                blade.base.set(0f, 0f, 0.3f);
                blade.tip.set(0f, 0f, 1.3f);
                blade.active = true;
            }
            case BEAM -> {
                Beam beam = world.add(carrier, new Beam());
                beam.style = id;
                beam.offset.set(-2f, 0f, 0f);
                beam.end.set(2f, 0f, 0f);
            }
        }
    }

    // ---- time ----

    /** Where the source is after some seconds. @param jump whether it was somewhere else before */
    private void place(double seconds, boolean jump) {
        Transform t = world.get(carrier, Transform.class);
        float s = (float) seconds;
        float y = centre.y + height;
        turn.idt();
        boolean jumps = jump;
        switch (motion) {
            case STAND -> position.set(centre.x, y, centre.z);
            case CIRCLE -> {
                float a = s * MathUtils.PI2 / 3f;
                position.set(centre.x + MathUtils.cos(a) * 2.2f, y, centre.z + MathUtils.sin(a) * 2.2f);
                turn.setFromAxisRad(Vector3.Y, -a);
            }
            case FLY -> {
                float part = s % 1.6f;
                jumps |= part < STEP * 1.5f * speed;
                position.set(centre.x - 6f + part * 7.5f, y, centre.z);
                turn.setFromAxis(Vector3.Y, 90f);
            }
            case SWING -> {
                float part = Math.min(1f, s % SWING_EVERY / SWING_LASTS);
                position.set(centre.x, y, centre.z);
                turn.setEulerAngles(-80f + 160f * part, 15f - 30f * part, 0f);
                BladeTrail blade = world.get(carrier, BladeTrail.class);
                if (blade != null) {
                    blade.active = part < 1f;
                }
            }
        }
        t.rotation.set(turn);
        if (jumps) {
            t.position.set(position);
            t.skipInterpolation();
        } else {
            t.position.set(position);
        }
        if (motion != Motion.SWING && world.has(carrier, BladeTrail.class)) {
            world.get(carrier, BladeTrail.class).active = true;
        }
    }

    private void move(float delta) {
        if (playing && world.isAlive(carrier)) {
            carried += delta * speed;
            place(carried, false);
        }
    }

    /** Once a frame: starts the effect, moves it, and starts it again when it is over. */
    void follow(float delta, float alpha) {
        particles.preview().pace(playing ? speed : 0f);
        if (trail || world == null || !world.isAlive(carrier)) {
            return;
        }
        float went = playing ? delta * speed : 0f;
        if (handle == 0 || !particles.isPlaying(handle)) {
            over += went;
            if (handle == 0 && over == 0f && playing || loop && over > PAUSE) {
                begin();
            }
            return;
        }
        shown += went;
        Transform t = world.get(carrier, Transform.class);
        hand(t.getInterpolatedPosition(alpha, position), t.rotation);
    }

    private void hand(Vector3 at, Quaternion q) {
        particles.follow(handle, at, q, 1f, 1f);
    }

    private void begin() {
        stop();
        over = 0f;
        shown = 0f;
        particles.setSeed(seed + (loop ? step++ : 0));
        Transform t = world.get(carrier, Transform.class);
        handle = particles.play(id, t.position.x, t.position.y, t.position.z);
        if (handle != 0) {
            hand(t.position, t.rotation);
        }
    }

    /** From the start, with the seed that is shown. */
    void again() {
        step = 0;
        carried = 0.0;
        place(0.0, true);
        stop();
        over = 0f;
        if (!trail) {
            begin();
        }
    }

    /** One step of a sixtieth of a second. */
    void single() {
        playing = false;
        carried += STEP;
        place(carried, false);
        world.get(carrier, Transform.class).skipInterpolation();
        go(STEP);
    }

    private void go(float seconds) {
        if (handle != 0 && particles.isPlaying(handle)) {
            Transform t = world.get(carrier, Transform.class);
            hand(t.position, t.rotation);
            shown += seconds;
        }
        particles.preview().advance(seconds);
    }

    /** Shows the effect as it is so long after its start. */
    void show(float seconds) {
        again();
        playing = false;
        int steps = Math.max(1, Math.min(300, (int) Math.ceil(seconds / STEP)));
        for (int i = 0; i < steps; i++) {
            carried += seconds / steps;
            place(carried, false);
            go(seconds / steps);
        }
        world.get(carrier, Transform.class).skipInterpolation();
    }

    /** Seconds since it began. */
    float seconds() {
        return shown;
    }

    int carrier() {
        return carrier;
    }

    /** Where the source is now, for its shapes. */
    Vector3 at(Vector3 out) {
        return world == null || !world.isAlive(carrier) ? out.setZero()
                : out.set(world.get(carrier, Transform.class).position);
    }

    Quaternion turned(Quaternion out) {
        return world == null || !world.isAlive(carrier) ? out.idt()
                : out.set(world.get(carrier, Transform.class).rotation);
    }

    EffectPreview.Cost cost() {
        return particles.preview().cost();
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%s at %.2f s", id, shown);
    }
}
