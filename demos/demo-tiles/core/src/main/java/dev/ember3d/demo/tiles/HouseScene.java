package dev.ember3d.demo.tiles;

import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Plane;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.render.Model;
import dev.ember3d.terrain.TerrainPlantSystem;

/**
 * A house of tiles in two storeys (F3-109). Walk with WASD or the stick, tap to shoot, E breaks the wall in front of
 * the player. Below, the upper storey is hidden.
 */
final class HouseScene extends Scene {

    /** How long the tiles that changed may take in a frame. */
    private static final long TILE_NANOS = 2_000_000L;
    private static final float ARM = 3f;

    private final String map;
    private HousePlay play;
    private Label caption;
    private int mark = World.NONE;
    private String did = "";
    private int storey = -1;
    private int entities;
    private final Ray ray = new Ray();
    private final Plane floor = new Plane(Vector3.Y, 0f);
    private final Vector3 aim = new Vector3();

    HouseScene(String map) {
        this.map = map;
    }

    @Override
    protected void enter(EngineContext context) {
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        play = new HousePlay(world(), context.assets(), context.prefabs(), context.events(), map);
        if (play.level.terrain() != null) {
            context.renderer().graphics().instancedShadows = true;   // of the trees
            context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());
            world().addSystem(new TerrainPlantSystem(world(), context.renderer()));
        }
        context.renderer().environment().show(play.level.environment());
        TopDownCamera camera = world().add(world().create(), new TopDownCamera());
        camera.distance = 17f;
        camera.pitch = 52f;
        camera.yaw = 180f;   // the door is on the near side
        if (play.player != World.NONE) {
            camera.target = world().ref(play.player);
        }
        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
        Table row = new Table();
        row.setFillParent(true);
        row.top().left().pad(ui().dp(12f));
        caption = new Label("", ui().skin());
        row.add(caption).expandX().left();
        TextButton city = new TextButton("City", ui().skin());
        city.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                context().scenes().replace(new CityScene());
            }
        });
        TextButton dungeon = new TextButton("Dungeon", ui().skin());
        dungeon.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                context().scenes().replace(new DungeonScene(1L));
            }
        });
        TextButton hills = new TextButton("Hills", ui().skin());
        hills.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                context().scenes().replace(new HouseScene(TilesDemo.HILLS));
            }
        });
        row.add(hills).padRight(ui().dp(8f));
        row.add(dungeon).padRight(ui().dp(8f));
        row.add(city).padRight(ui().dp(8f));
        ui().stage().addActor(row);
        context.renderer().materials().warmUp(world());
    }

    @Override
    protected void update(float delta) {
        if (play.player != World.NONE) {
            control();
        }
        play.update(System.nanoTime() + TILE_NANOS, delta);
        String guard = play.guard == World.NONE ? "" : "   |   the guard: "
                + world().get(play.guard, Brain.class).state;
        caption.setText("WASD: walk   tap: shoot   E: break a wall   L: the city" + guard + did
                + (play.gates.told.isEmpty() ? "" : "\n" + play.gates.told));
    }

    private void control() {
        Vector3 at = world().get(play.player, Transform.class).position;
        int now = play.tiles == null ? 0 : play.tiles.storey(at.y + 1f);
        if (now != storey || entities != play.level.entities().size) {
            storey = now;
            entities = play.level.entities().size;
            hideAbove();
        }
        if (context().input().justPressed("change")) {
            context().scenes().replace(new CityScene());
        }
        if (context().input().justPressed("shoot")) {
            floor.set(0f, 1f, 0f, -at.y - 1.1f);
            if (Intersector.intersectRayPlane(context().input().pointerRay(ray), floor, aim)) {
                aim.sub(at);
                shot(play.shoot(aim.x, aim.z));
            }
        }
        if (context().input().justPressed("break")) {
            aim.set(0f, 0f, 1f).mul(world().get(play.player, Transform.class).rotation);
            boolean met = play.shoot(aim.x, aim.z);
            shot(met);
            did = met && play.hit.distance < ARM && play.breakHit() ? "\nThe wall is gone" : "\nNo wall in front";
        }
    }

    private void shot(boolean met) {
        world().destroy(mark);
        mark = World.NONE;
        did = "";
        if (met) {
            mark = world().create();
            world().add(mark, new Transform()).teleport(play.hit.point);
            Model model = new Model("model.mark");
            model.material = "material.tiles";
            world().add(mark, model);
            did = "\nThe shot met " + (play.hit.entity == play.guard ? "the guard" : world().name(play.hit.entity));
        }
    }

    /** Hides the storeys above the player, and what stands there. */
    private void hideAbove() {
        IntArray all = play.level.entities();
        for (int i = 0; i < all.size; i++) {
            Model model = world().isAlive(all.get(i)) ? world().get(all.get(i), Model.class) : null;
            String name = model == null ? null : world().name(all.get(i));
            if (name == null || all.get(i) == play.player || all.get(i) == play.guard) {
                continue;
            }
            String[] parts = name.split(" ");   // tiles: the map's name, the storey, where
            int its = parts.length > 2 && parts[1].matches("-?[0-9]+") ? Integer.parseInt(parts[1])
                    : play.tiles == null ? 0 : play.tiles.storey(world().get(all.get(i), Transform.class).position.y
                    + 0.1f);
            model.visible = its <= storey;
        }
    }

    @Override
    protected void exit() {
        if (play != null) {
            play.dispose();
        }
    }
}
