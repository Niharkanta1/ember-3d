package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.character.TwinStickControl;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.ArrayList;
import java.util.List;

/**
 * One map to walk and fight in, for trying it out from the editor (F3-058, dev builds): the run's player, weapons and
 * enemies, without doors, loot, stations, the minimap and saving. The player starts at the spawn point {@value #PLAYER}
 * with the pistol, and fights of a room's spawners start at once. After a death the map starts again; Esc goes to the
 * title.
 */
final class MapScene extends Scene {

    /** The tag of the spawn point the player starts at; without one the player starts in the origin. */
    static final String PLAYER = "player";
    /** 96 m of ways for the enemies. */
    private static final int NAV_CELLS = 192;
    /** Cells this near a broken prop's middle are marked again, metres along X and Z. */
    private static final float PROP_REACH = 2f;

    private final String map;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final IntArray justDied = new IntArray();
    private FightSystems fight;
    private Health playerHealth;
    private TwinStickControl stick;
    private TopDownCamera rig;
    private Label caption;
    private int shownHealth = -1;
    private int player;
    /** The enemies' ways, {@value #NAV_CELLS} cells around the player's start; marked once, and where a prop broke. */
    private NavGrid grid;
    private NavGridBuilder ways;
    /** Where props broke in the last frame, as x, z pairs. */
    private final FloatArray broken = new FloatArray();
    private final Vector3 where = new Vector3();
    private float restartIn = -1f;

    MapScene(String map) {
        this.map = map;
    }

    @Override
    protected void enter(EngineContext context) {
        shownHealth = -1;   // the same object starts again after a death
        restartIn = -1f;
        justDied.clear();
        context.time().setPaused(false);
        context.renderer().lighting().ambientIntensity = 0.45f;
        GameSettings settings = GameSettings.read(context.saves().settings());
        settings.apply(context.renderer());
        context.renderer().decals().setCapacity(100);
        FightSystems.addSun(world());
        grid = new NavGrid(NAV_CELLS, NAV_CELLS, FightSystems.NAV_CELL, 0f, 0f);
        fight = new FightSystems(context, world(), grid);
        ways = new NavGridBuilder(fight.collision, world());
        broken.clear();

        Level level = new LevelLoader(context.assets(), context.prefabs()).setStrict(true).load(world(), map);
        Vector3 at = start(world(), level);
        grid.moveBy(grid.cellX(at.x) - NAV_CELLS / 2, grid.cellZ(at.z) - NAV_CELLS / 2);
        fight.collision.step();
        ways.build(grid);
        player = context.prefabs().spawn(world(), "prefab.player", at.x, 0f, at.z);
        world().setName(player, "player");
        playerHealth = world().get(player, Health.class);
        ShooterWeapons.parse(context.assets().get("world.weapons", JsonValue.class), "world.weapons")
                .equip(world(), context.prefabs(), player, ShooterWeapons.START);
        stick = world().get(player, TwinStickControl.class);
        settings.apply(stick);

        rig = world().add(world().create(), new TopDownCamera());
        rig.target = world().ref(player);
        rig.pitch = RunScene.PITCH;
        rig.distance = RunScene.DISTANCE;
        rig.smoothing = 6f;
        rig.lookAhead = 2.5f;
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));

        subscriptions.add(context.events().on(Died.class, e -> justDied.add(e.entity())));
        startFights(world(), level);

        caption = new Label("", ui().skin());
        Table top = new Table();
        top.setFillParent(true);
        top.setTouchable(Touchable.disabled);
        top.top().add(caption).pad(ui().dp(10f));
        ui().stage().addActor(top);
    }

    /** Where the player starts: the first {@value #PLAYER} spawn point, or the origin. */
    static Vector3 start(World world, Level level) {
        IntArray points = level.spawnPoints(PLAYER, new IntArray());
        return points.isEmpty() ? new Vector3() : world.transforms().getWorldPosition(points.first(), new Vector3());
    }

    /** Starts the spawners that wait for a room's fight: a map has no doors to walk through. */
    static void startFights(World world, Level level) {
        for (int i = 0; i < level.entities().size; i++) {
            Spawner s = world.get(level.entities().get(i), Spawner.class);
            if (s != null && Rooms.FIGHT.equals(s.waitFor)) {
                s.started = true;
            }
        }
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("pause")) {
            context().scenes().replace(new TitleScene(new ShooterGame.Options()));
            return;
        }
        for (int i = 0; i < broken.size; i += 2) {
            float x = broken.get(i);
            float z = broken.get(i + 1);
            ways.build(grid, x - PROP_REACH, z - PROP_REACH, x + PROP_REACH, z + PROP_REACH);
        }
        broken.clear();
        for (int i = 0; i < justDied.size; i++) {
            int e = justDied.get(i);
            if (e == player) {
                restartIn = RunScene.RESPAWN_SECONDS;
                world().remove(e, TwinStickControl.class);
                FightSystems.stop(world(), e);
            } else if (world().isAlive(e)) {
                world().transforms().getWorldPosition(e, where);
                broken.add(where.x, where.z);   // where an enemy fell nothing changes
                fight.died(e);
            }
        }
        justDied.clear();
        fight.updateCorpses(delta);
        if (restartIn < 0f && stick.aiming) {
            rig.aim.set(stick.aimX, 0f, stick.aimZ);
        } else {
            rig.aim.setZero();
        }
        if (playerHealth.current != shownHealth) {
            shownHealth = playerHealth.current;
            caption.setText(map + "   Health " + shownHealth + "/" + playerHealth.max);
        }
        if (restartIn >= 0f) {
            restartIn -= delta;
            if (restartIn < 0f) {
                context().scenes().restart();
            }
        }
    }

    /** The saved map starts anew; a broken one is reported and tried again after the next save. */
    @Override
    protected boolean onAssetReloaded(AssetReloaded event) {
        if (!event.id().equals(map)) {
            return false;
        }
        context().scenes().restart();
        return true;
    }

    @Override
    protected void exit() {
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
    }
}
