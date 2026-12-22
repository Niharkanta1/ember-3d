package dev.ember3d.demo.tiles;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.RoomModules;
import java.util.Locale;

/**
 * A dungeon from a seed (F3-111): find the key, then the gate of the boss's room. What is over the player is hidden.
 * L or the button throws the next one.
 */
final class DungeonScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final long LOAD_NANOS = 8_000_000L;
    /** Layouts whose number the phone writes, to compare with the desktop's. */
    static final int GOLDEN = 20;

    private final String dungeon;
    private final Long seed;   // null: as the editor shows it
    private DungeonPlay play;
    private Label caption;
    private TopDownCamera camera;
    private boolean ready;
    private int storey = -1;
    private long begun;
    private long built;
    private final IntArray some = new IntArray();

    DungeonScene(long seed) {
        this(DungeonPlay.RULES, seed);
    }

    DungeonScene(String dungeon, Long seed) {
        this.dungeon = dungeon;
        this.seed = seed;
    }

    @Override
    protected void enter(EngineContext context) {
        if (TilesDemo.measure) {
            measure(context);
        }
        begun = System.nanoTime();
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        play = new DungeonPlay(world(), context.assets(), context.prefabs(), context.events(),
                DungeonPlay.layout(context.assets(), dungeon, seed));
        context.renderer().environment().show("env.day");
        camera = world().add(world().create(), new TopDownCamera());
        camera.distance = 17f;
        camera.pitch = 58f;
        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
        Table row = new Table();
        row.setFillParent(true);
        row.top().left().pad(ui().dp(12f));
        caption = new Label("Building ...", ui().skin());
        row.add(caption).expandX().left();
        row.add(button("Next dungeon", () -> next(play.layout.seed() + 1))).padRight(ui().dp(8f));
        row.add(button("House", () -> context().scenes().replace(TilesDemo.mapScene(TilesDemo.HOUSE))))
                .padRight(ui().dp(8f));
        ui().stage().addActor(row);
    }

    private TextButton button(String text, Runnable tapped) {
        TextButton out = new TextButton(text, ui().skin());
        out.addListener(new ActorGestureListener() {
            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                tapped.run();
            }
        });
        return out;
    }

    private void next(long which) {
        context().scenes().replace(new DungeonScene(dungeon, which));
    }

    private static void measure(EngineContext context) {
        DungeonGenerator generator = DungeonPlay.generator(context.assets());
        String large = context.assets().get(DungeonPlay.RULES, JsonValue.class).toJson(JsonWriter.OutputType.json)
                .replace("[36,36]", "[64,64]").replace("[11,13]", "[40,40]");
        DungeonGenerator forty = new DungeonGenerator(DungeonRules.parse(new JsonReader().parse(large), "forty rooms"),
                new RoomModules(context.assets(), 2f));
        forty.generate(-1L);
        long begin = System.nanoTime();
        for (int i = 0; i < GOLDEN; i++) {
            forty.generate(i);
        }
        tell(String.format(Locale.ROOT, "%d rooms, %.1f ms each", forty.generate(1L).rooms().size(),
                (System.nanoTime() - begin) / 1e6 / (GOLDEN + 1)));
        long start = System.nanoTime();
        long sum = golden(generator);
        tell(String.format(Locale.ROOT, "dungeons %016x, %.1f ms each", sum,
                (System.nanoTime() - start) / 1e6 / GOLDEN));
    }

    /** One number for the first layouts of the crypt. */
    static long golden(DungeonGenerator generator) {
        long sum = 0L;
        for (int i = 0; i < GOLDEN; i++) {
            sum = sum * 31L + generator.generate(i).hash();
        }
        return sum;
    }

    private static void tell(String line) {
        LOG.info(line);
        TilesDemo.out.accept(line);
    }

    @Override
    protected void update(float delta) {
        if (!ready) {
            boolean wasBuilt = built != 0L;
            ready = play.load(System.nanoTime() + LOAD_NANOS);
            if (!wasBuilt && play.built()) {
                built = System.nanoTime();
            }
            if (!ready) {
                return;
            }
            tell(String.format(Locale.ROOT, "%s: generated and built in %.0f ms, navmesh %.0f ms", play.layout,
                    (built - begun) / 1e6, (System.nanoTime() - built) / 1e6));
            camera.target = world().ref(play.player);
            context().renderer().materials().warmUp(world());
        }
        if (context().input().justPressed("change")) {
            next(play.layout.seed() + 1);
            return;
        }
        play.update(delta);
        Vector3 at = world().get(play.player, Transform.class).position;
        int now = play.build.tiles().storey(at.y + 1f);
        if (now != storey) {
            storey = now;
            for (int s = 0; s < play.layout.storeys(); s++) {
                some.clear();
                play.build.entities(s, some);
                for (int i = 0; i < some.size; i++) {
                    show(some.get(i), s <= now);
                }
            }
        }
        for (int i = 0; i < play.guards.size; i++) {
            int guard = play.guards.get(i);
            show(guard, world().get(guard, Transform.class).position.y < now * 3f + 2f);
        }
        caption.setText("WASD: walk   L: the next dungeon   |   dungeon " + play.layout.seed() + ", storey " + now
                + (play.held.isEmpty() ? "" : ", you have " + String.join(", ", play.held)) + "\n" + play.told);
    }

    private void show(int entity, boolean visible) {
        Model model = entity == World.NONE ? null : world().get(entity, Model.class);
        if (model != null) {
            model.visible = visible;
        }
    }

    @Override
    protected void exit() {
        if (play != null) {
            play.dispose();
        }
    }
}
