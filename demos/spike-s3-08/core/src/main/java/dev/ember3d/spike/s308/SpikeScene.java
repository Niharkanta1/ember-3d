package dev.ember3d.spike.s308;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Spike S3-08 (throwaway): generation and persistence budgets (ADR3-006). At start it checks determinism (a digest of
 * 400 generated sectors, compared across desktop and Android by eye), then generates and loads sector (0, 0). After
 * 3 seconds it generates and loads the next sector while the game runs (generation "on approach"), and after 6 seconds
 * it runs the persistence test: 50 explored rooms with changes, saved in two layouts, loaded back, and reapplied to
 * a reloaded sector. Results go to the log and to the caption (the phone's logcat shows no app lines).
 *
 * <p>N (or a tap) regenerates everything with the next world seed; E (or a double tap) adds the next sector; P runs
 * the persistence test again.
 */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");

    static final int ROOMS = 20;
    static final int EXPLORED = 50;
    static final int DIGEST_SEEDS = 100;
    static final int[][] DIGEST_SECTORS = {{0, 0}, {1, 0}, {0, 1}, {-1, -1}};
    static final float APPROACH_AT = 3f;
    static final float PERSIST_AT = 6f;
    /** F3-036: the whole sector is measured from 8 to 10 s, then the game camera from 1 to 3 s after switching. */
    static final float GAME_CAMERA_AT = 10.5f;
    static final float WINDOW = 2f;
    static final int SAVE_SLOT = 1;

    /** One loaded sector: its layout, its rooms' levels, and the doors, caps and exits made for it. */
    private static final class Loaded {
        final SectorLayout layout;
        final List<Level> levels = new ArrayList<>();
        final IntArray pieces = new IntArray();
        int entities;
        long nanos;

        Loaded(SectorLayout layout) {
            this.layout = layout;
        }
    }

    private ModuleSet modules;
    private SectorGenerator generator;
    private LevelLoader loader;
    private final List<Loaded> loaded = new ArrayList<>();
    private long worldSeed = 20261214L;
    private float time;
    private boolean approached;
    private boolean persisted;
    private OrbitCamera orbit;
    private Label caption;
    private final Matrix4 matrix = new Matrix4();
    private String digestLine = "";
    private String sectorLine = "";
    private String wholeLine = "";
    private String gameLine = "";
    private boolean gameCamera;
    private boolean switched;
    private float windowTime;
    private int windowFrames;
    private long windowCalls;
    private long windowCulled;
    private float windowDelta;
    private String firstSectorLine = "";
    private String approachLine = "";
    private String persistLine = "";
    private String shownCaption = "";
    /** The world flags of the last persistence test (layout B), applied when a sector loads. */
    private WorldFlags states;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().lighting().ambientIntensity = 0.45f;
        addSun();
        modules = new ModuleSet(context.assets().get("rooms.modules", JsonValue.class));
        generator = new SectorGenerator(modules);
        loader = new LevelLoader(context.assets(), context.prefabs()).setStrict(context.config().devMode);
        addCamera(context);
        addCaption();
        checkDeterminism();
        loadSector(0, 0);
        long t0 = System.nanoTime();
        context.renderer().materials().warmUp(world());
        LOG.info(String.format(Locale.ROOT, "Shader warm-up after the first sector: %.1f ms", ms(System.nanoTime() - t0)));
    }

    private void addSun() {
        int sun = world().create();
        Transform t = new Transform();
        t.position.set(30f, 40f, 20f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, t);
        DirectionalLight light = new DirectionalLight();
        light.color.set(1f, 0.95f, 0.88f, 1f);
        light.intensity = 3f;
        world().add(sun, light);
        context().renderer().lighting().shadowDistance = 120f;
    }

    private void addCamera(EngineContext context) {
        int camera = world().create();
        orbit = world().add(camera, new OrbitCamera());
        orbit.maxDistance = 400f;
        aimAt(0);
        orbit.pitch = 60f;
        orbit.autoRotate = 4f;
        orbit.fieldOfView = 50f;
        context.renderer().camera().far = 600f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
    }

    /** Frames sectors 0 to {@code last} along X: the camera looks at their middle from far enough to see them. */
    private void aimAt(int last) {
        float size = SectorGenerator.GRID * modules.cell;
        float centre = (SectorGenerator.GRID / 2f - 0.5f) * modules.cell;
        orbit.focus.set(centre + last * size / 2f, 0f, centre);
        orbit.distance = 115f * (1f + 0.6f * last);
    }

    private void addCaption() {
        caption = new Label("", ui().skin());
        caption.setAlignment(Align.left);
        Table panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.add(caption).pad(ui().dp(6f), ui().dp(10f), ui().dp(6f), ui().dp(10f));
        Table root = new Table();
        root.setFillParent(true);
        root.bottom().left();   // the debug overlay is at the top left
        root.add(panel).pad(ui().dp(8f));
        root.setTouchable(Touchable.disabled);
        ui().stage().addActor(root);
    }

    // ---- determinism ------------------------------------------------------------------------------------------

    private void checkDeterminism() {
        List<Long> times = new ArrayList<>();
        long t0 = System.nanoTime();
        long digest = SectorGenerator.digest(generator, DIGEST_SEEDS, DIGEST_SECTORS, ROOMS, times);
        long total = System.nanoTime() - t0;
        long max = 0;
        int fallbacks = 0;
        int short20 = 0;
        for (long t : times) {
            max = Math.max(max, t);
        }
        for (int seed = 1; seed <= DIGEST_SEEDS; seed++) {
            SectorLayout l = generator.generate(seed, 0, 0, ROOMS);
            fallbacks += l.bossFallbacks;
            if (l.rooms.size() < ROOMS) {
                short20++;
            }
        }
        digestLine = String.format(Locale.ROOT,
                "Digest of %d sectors: %016x | layout only: %.3f ms avg, %.3f ms max | boss fallbacks %d/%d, "
                        + "short sectors %d/%d",
                times.size(), digest, ms(total) / times.size(), ms(max), fallbacks, DIGEST_SEEDS, short20,
                DIGEST_SEEDS);
        LOG.info(digestLine);
    }

    // ---- generation and loading -------------------------------------------------------------------------------

    private Loaded loadSector(int sx, int sz) {
        long t0 = System.nanoTime();
        SectorLayout layout = generator.generate(worldSeed, sx, sz, ROOMS);
        long generated = System.nanoTime();
        Loaded l = load(layout);
        long t1 = System.nanoTime();
        loaded.add(l);
        sectorLine = String.format(Locale.ROOT,
                "Sector (%d, %d), seed %d: %d rooms, %d doors, %d caps, %d exits, hash %016x | generate %.2f ms, "
                        + "load %.1f ms, %d entities",
                sx, sz, worldSeed, layout.rooms.size(), layout.connections.size(), layout.count(SectorGenerator.CAPPED),
                layout.exits.size, layout.hash, ms(generated - t0), ms(t1 - generated), l.entities);
        LOG.info(sectorLine);
        if (firstSectorLine.isEmpty()) {
            firstSectorLine = sectorLine;
        }
        return l;
    }

    private Loaded load(SectorLayout layout) {
        long t0 = System.nanoTime();
        Loaded l = new Loaded(layout);
        float cell = modules.cell;
        float ox = layout.sx * SectorGenerator.GRID * cell;
        float oz = layout.sz * SectorGenerator.GRID * cell;
        for (int r = 0; r < layout.rooms.size(); r++) {
            SectorLayout.Room room = layout.rooms.get(r);
            RoomModule module = modules.get(room.module);
            matrix.setToTranslation(ox + room.x * cell, 0f, oz + room.z * cell).rotate(Vector3.Y, 90f * room.rotation);
            Level level = loader.load(world(), module.id, matrix);
            l.levels.add(level);
            l.entities += level.entities().size;
            String key = RoomStates.key(layout.sx, layout.sz, r);
            if (states != null && states.has(key)) {
                RoomStates.apply(states.getString(key, ""), level, world(), module.props);
            }
        }
        for (int r = 0; r < layout.rooms.size(); r++) {
            SectorLayout.Room room = layout.rooms.get(r);
            int[][] sockets = modules.get(room.module).sockets;
            int doorsOpened = states == null ? 0
                    : RoomStates.doors(states.getString(RoomStates.key(layout.sx, layout.sz, r), ""));
            for (int s = 0; s < sockets.length; s++) {
                int link = room.links[s];
                String prefab;
                if (link >= 0) {
                    int[] c = layout.connections.get(link);
                    if (c[0] != (r << 8 | s) || (doorsOpened & (1 << s)) != 0) {
                        continue;   // one door per connection, and none once opened
                    }
                    prefab = c[4] == 1 ? "prefab.locked" : "prefab.door";
                } else if (link == SectorGenerator.EXIT) {
                    prefab = "prefab.exit";
                } else {
                    prefab = "prefab.cap";
                }
                int side = (sockets[s][2] + room.rotation) & 3;
                float x = ox + (room.x + SectorGenerator.rotX(sockets[s][0], sockets[s][1], room.rotation)
                        + SectorGenerator.DX[side] * 0.5f) * cell;
                float z = oz + (room.z + SectorGenerator.rotZ(sockets[s][0], sockets[s][1], room.rotation)
                        + SectorGenerator.DZ[side] * 0.5f) * cell;
                int e = context().prefabs().spawn(world(), prefab, x, 0f, z);
                world().get(e, Transform.class).setRotation(90f * side, 0f, 0f);
                l.pieces.add(e);
                l.entities++;
            }
        }
        l.nanos = System.nanoTime() - t0;
        return l;
    }

    private void unloadAll() {
        for (Loaded l : loaded) {
            for (Level level : l.levels) {
                level.unload();
            }
            for (int i = 0; i < l.pieces.size; i++) {
                world().destroy(l.pieces.get(i));
            }
        }
        loaded.clear();
    }

    // ---- persistence ------------------------------------------------------------------------------------------

    /**
     * 50 explored rooms across three sectors: every one cleared, its connected doors opened, about half its props
     * destroyed and some loot taken. Saved in two layouts (A: one flag per changed field; B: one string per room),
     * written to a save slot, read back, checked, and applied to a reloaded sector (0, 0).
     */
    private void persistenceTest() {
        int[][] sectors = {{0, 0}, {1, 0}, {0, 1}};
        List<SectorLayout> layouts = new ArrayList<>();
        for (int[] s : sectors) {
            layouts.add(generator.generate(worldSeed, s[0], s[1], ROOMS));
        }
        RandomXS128 random = new RandomXS128(42L);
        WorldFlags a = new WorldFlags(context().events());
        WorldFlags b = new WorldFlags(context().events());
        int explored = 0;
        for (SectorLayout layout : layouts) {
            for (int r = 0; r < layout.rooms.size() && explored < EXPLORED; r++, explored++) {
                SectorLayout.Room room = layout.rooms.get(r);
                RoomModule module = modules.get(room.module);
                int doors = 0;
                for (int s = 0; s < room.links.length; s++) {
                    if (room.links[s] >= 0) {
                        doors |= 1 << s;
                    }
                }
                int props = 0;
                for (int p = 0; p < module.props; p++) {
                    if (random.nextBoolean()) {
                        props |= 1 << p;
                    }
                }
                int loot = random.nextInt(4);
                String key = RoomStates.key(layout.sx, layout.sz, r);
                a.set(key + ".c", true);
                a.set(key + ".d", doors);
                if (props != 0) {
                    a.set(key + ".p", props);
                }
                if (loot != 0) {
                    a.set(key + ".l", loot);
                }
                b.set(key, RoomStates.encode(doors, props, loot));
            }
        }
        SaveData dataA = header(layouts);
        a.save(dataA);
        SaveData dataB = header(layouts);
        b.save(dataB);
        int sizeA = dataA.toJson().length();
        int sizeB = dataB.toJson().length();

        long t0 = System.nanoTime();
        SaveResult saved = context().saves().save(SAVE_SLOT, new SlotMeta("spike", time, "S3-08 persistence"), dataB);
        long t1 = System.nanoTime();
        LoadResult read = context().saves().load(SAVE_SLOT);
        long t2 = System.nanoTime();
        boolean same = false;
        boolean layoutsSame = false;
        if (saved.ok() && read.ok()) {
            WorldFlags back = new WorldFlags(context().events());
            back.load(read.data());
            same = back.keys().equals(b.keys());
            for (String k : b.keys()) {
                same &= back.getString(k, "?").equals(b.getString(k, "!"));
            }
            long seed = Long.parseLong(read.data().getString("seed", "0"));
            layoutsSame = true;
            for (SectorLayout layout : layouts) {
                layoutsSame &= generator.generate(seed, layout.sx, layout.sz, ROOMS).hash == layout.hash;
            }
            states = back;
        }
        // reload sector (0, 0) with the saved changes applied
        unloadAll();
        aimAt(0);
        long t3 = System.nanoTime();
        Loaded l = load(generator.generate(worldSeed, 0, 0, ROOMS));
        long t4 = System.nanoTime();
        loaded.add(l);
        persistLine = String.format(Locale.ROOT,
                "Persistence, %d rooms: save A (a flag per field) %d B, B (a string per room) %d B | slot save %.1f ms "
                        + "(%s), load %.1f ms | flags back %s, layouts regenerate %s | sector reload with changes %.1f ms",
                explored, sizeA, sizeB, ms(t1 - t0), saved.ok() ? "ok" : saved.error(), ms(t2 - t1),
                same ? "equal" : "DIFFERENT", layoutsSame ? "equal" : "DIFFERENT", ms(t4 - t3));
        LOG.info(persistLine);
    }

    private SaveData header(List<SectorLayout> layouts) {
        SaveData data = new SaveData();
        data.set("seed", Long.toString(worldSeed));
        data.set("generator", SectorGenerator.VERSION);
        StringBuilder sectors = new StringBuilder();
        for (SectorLayout l : layouts) {
            sectors.append(sectors.length() == 0 ? "" : ";").append(l.sx).append(',').append(l.sz);
        }
        data.set("sectors", sectors.toString());
        return data;
    }

    // ---- frame --------------------------------------------------------------------------------------------------

    @Override
    protected void update(float delta) {
        time += delta;
        if (!approached && time >= APPROACH_AT) {
            approached = true;
            approach();
        } else if (!persisted && time >= PERSIST_AT) {
            persisted = true;
            persistenceTest();
        } else if (!switched && time >= GAME_CAMERA_AT) {
            switched = true;
            wholeLine = closeWindow("Whole sector view");
            setGameCamera(true);
        }
        measure(delta);
        if (context().input().justPressed("regenerate")) {
            worldSeed++;
            states = null;
            unloadAll();
            loadSector(0, 0);
            aimAt(0);
        } else if (context().input().justPressed("nextSector")) {
            approach();
        } else if (context().input().justPressed("persistence")) {
            persistenceTest();
        } else if (context().input().justPressed("gameCamera")) {
            setGameCamera(!gameCamera);
        }
        showCaption();
    }

    /**
     * F3-036: the camera of the first game (GD3-001), 20 m from the start room of the first loaded sector, 55 degrees
     * down, with the default 30 m shadow box; or back to the whole-sector view.
     */
    private void setGameCamera(boolean on) {
        gameCamera = on;
        resetWindow();
        if (!on) {
            orbit.pitch = 60f;
            orbit.autoRotate = 4f;
            context().renderer().lighting().shadowDistance = 120f;
            aimAt(loaded.size() - 1);
            return;
        }
        Loaded first = loaded.get(0);
        SectorLayout.Room start = first.layout.rooms.get(0);
        float cell = modules.cell;
        orbit.focus.set(first.layout.sx * SectorGenerator.GRID * cell + start.x * cell, 0f,
                first.layout.sz * SectorGenerator.GRID * cell + start.z * cell);
        orbit.distance = 20f;
        orbit.pitch = 55f;
        orbit.yaw = 0f;
        orbit.autoRotate = 0f;
        context().renderer().lighting().shadowDistance = 30f;
    }

    /** Averages render calls, culled models and frame time over {@link #WINDOW} seconds, a second after a change. */
    private void measure(float delta) {
        if (time < PERSIST_AT + 1f) {
            return;
        }
        windowTime += delta;
        if (windowTime < 1f || windowTime > 1f + WINDOW) {
            if (gameCamera && windowTime > 1f + WINDOW && gameLine.isEmpty()) {
                gameLine = closeWindow("Game camera (20 m, 55 degrees, 30 m shadow box)");
            }
            return;
        }
        windowFrames++;
        windowCalls += context().renderer().renderCallsLastFrame();
        windowCulled += context().renderer().culledLastFrame();
        windowDelta += delta;
    }

    private String closeWindow(String what) {
        int n = Math.max(1, windowFrames);
        String line = String.format(Locale.ROOT, "%s: render calls %d, culled %d, frame %.2f ms avg (culling %s)",
                what, windowCalls / n, windowCulled / n, windowDelta * 1000f / n,
                SpikeDemo.VIEW_CULLING ? "on" : "off");
        LOG.info(line);
        return line;
    }

    private void resetWindow() {
        windowTime = 0f;
        windowFrames = 0;
        windowCalls = 0;
        windowCulled = 0;
        windowDelta = 0f;
        gameLine = "";
    }

    /** Generates and loads the next sector east of the last one while the game runs, and measures that frame. */
    private void approach() {
        Loaded last = loaded.get(loaded.size() - 1);
        long t0 = System.nanoTime();
        Loaded l = loadSector(last.layout.sx + 1, last.layout.sz);
        long t1 = System.nanoTime();
        aimAt(loaded.size() - 1);
        approachLine = String.format(Locale.ROOT,
                "On approach: sector (%d, %d) generated and loaded inside one frame: %.1f ms (%d entities, render "
                        + "calls last frame %d)",
                l.layout.sx, l.layout.sz, ms(t1 - t0), l.entities, context().renderer().renderCallsLastFrame());
        LOG.info(approachLine);
    }

    private void showCaption() {
        StringBuilder text = new StringBuilder();
        text.append("S3-08  N: new seed   E: next sector   P: persistence test   C: game camera\n");
        text.append(digestLine).append('\n').append(firstSectorLine);
        if (!sectorLine.equals(firstSectorLine)) {
            text.append('\n').append(sectorLine);
        }
        if (!approachLine.isEmpty()) {
            text.append('\n').append(approachLine);
        }
        if (!persistLine.isEmpty()) {
            text.append('\n').append(persistLine);
        }
        if (!wholeLine.isEmpty()) {
            text.append('\n').append(wholeLine);
        }
        if (!gameLine.isEmpty()) {
            text.append('\n').append(gameLine);
        }
        String s = text.toString().replace(" | ", "\n    ");
        if (!s.equals(shownCaption)) {
            shownCaption = s;
            caption.setText(s);
        }
    }

    private static double ms(long nanos) {
        return nanos / 1e6;
    }
}
