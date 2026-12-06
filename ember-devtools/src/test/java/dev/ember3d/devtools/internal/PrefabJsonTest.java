package dev.ember3d.devtools.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * "Copy as prefab JSON" (F3-006; Ember2D F-018): the output spawns an equal entity through the prefab library
 * (F3-003). Ported from Ember2D with 3D components in place of its sprite, collider and text.
 */
class PrefabJsonTest {

    enum Mode { WALK, RUN }

    /** A game component with one field of each kind the prefab format holds. */
    public static final class Glider {
        public float speed = 1f;
        public int lives = 3;
        public boolean flying;
        public String label;
        public Mode mode = Mode.WALK;
        public final Color tint = new Color(Color.WHITE);
        public final Vector2 offset = new Vector2();
        public final Vector3 velocity = new Vector3();
        public final Quaternion aim = new Quaternion();
        public final Rectangle bounds = new Rectangle();
        public final ObjectMap<String, String> tags = new ObjectMap<>();
    }

    private final Map<String, JsonValue> files = new HashMap<>();
    private final ComponentRegistry registry = new ComponentRegistry().register(Glider.class, Glider::new);
    private final PrefabLibrary prefabs = new PrefabLibrary(registry, new Assets() {
        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            return null;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            return null;
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }
    }, new DefaultEventBus(false));

    static boolean sameRotation(Quaternion a, Quaternion b) {
        return Math.abs(a.dot(b)) > 0.99999f;   // q and -q are the same rotation; about 0.5 degrees at most
    }

    int copy(World world, int entity) {
        String json = PrefabJson.of(world, entity, registry);
        files.put("copy", new JsonReader().parse(json));
        return prefabs.spawn(world, "copy", 0f, 0f, 0f);
    }

    @Test
    void theCopiedJsonSpawnsAnEqualEntity() {
        World world = new World(false);
        int e = world.create();
        Transform t = world.add(e, Transform.class);
        t.position.set(5f, 6f, 7f);
        t.setRotation(30f, 0f, 0f);
        t.scale.set(2f, 3f, 4f);
        Glider m = world.add(e, new Glider());
        m.speed = 6.5f;
        m.flying = true;
        m.label = "hero";
        m.mode = Mode.RUN;
        m.tint.set(1f, 0.5f, 0f, 1f);
        m.offset.set(0f, 1.25f);
        m.velocity.set(1f, -2f, 3f);
        m.bounds.set(-0.5f, 0f, 1f, 1.5f);

        String json = PrefabJson.of(world, e, registry);
        int copy = copy(world, e);

        assertThat(json).doesNotContain("position").as("only changed fields").doesNotContain("lives");
        Transform ct = world.get(copy, Transform.class);
        assertThat(ct.position).as("the spawn position, not the copied one").isEqualTo(new Vector3());
        assertThat(sameRotation(ct.rotation, t.rotation)).isTrue();
        assertThat(ct.scale).isEqualTo(t.scale);
        Glider cm = world.get(copy, Glider.class);
        assertThat(cm.speed).isEqualTo(6.5f);
        assertThat(cm.lives).isEqualTo(3);
        assertThat(cm.flying).isTrue();
        assertThat(cm.label).isEqualTo("hero");
        assertThat(cm.mode).isEqualTo(Mode.RUN);
        assertThat(cm.tint).isEqualTo(m.tint);
        assertThat(cm.offset).isEqualTo(m.offset);
        assertThat(cm.velocity).isEqualTo(m.velocity);
        assertThat(cm.bounds).isEqualTo(m.bounds);
    }

    @Test
    void unregisteredComponentsAreLeftOut() {
        World world = new World(false);
        int e = world.create();
        world.add(e, Transform.class);
        world.add(e, new StringBuilder("not a component"));

        String json = PrefabJson.of(world, e, registry);

        JsonValue components = new JsonReader().parse(json).get("components");
        assertThat(components.size).isEqualTo(1);
        assertThat(components.child.name).isEqualTo("Transform");
    }

    @Test
    void rotationsAreEulerDegreesRoundedToAHundredth() {
        World world = new World(false);
        int e = world.create();
        world.add(e, Transform.class).setRotation(90f, 0f, 0f);
        world.add(e, new Glider()).aim.setEulerAngles(-45f, 30f, 10f);

        String json = PrefabJson.of(world, e, registry);
        JsonValue components = new JsonReader().parse(json).get("components");
        int copy = copy(world, e);

        assertThat(components.get("Transform").get("rotation").asFloatArray()).containsExactly(90f, 0f, 0f);
        assertThat(components.get("Glider").get("aim").asFloatArray()).containsExactly(-45f, 30f, 10f);
        assertThat(sameRotation(world.get(copy, Glider.class).aim, new Quaternion().setEulerAngles(-45f, 30f, 10f)))
                .isTrue();
    }

    @Test
    void stringMapsAreObjects() {
        World world = new World(false);
        int e = world.create();
        world.add(e, Transform.class);
        Glider m = world.add(e, new Glider());
        m.tags.put("team", "red");
        m.tags.put("role", "scout");

        String json = PrefabJson.of(world, e, registry);
        int copy = copy(world, e);

        JsonValue tags = new JsonReader().parse(json).get("components").get("Glider").get("tags");
        assertThat(tags.isObject()).isTrue();
        assertThat(tags.getString("team")).isEqualTo("red");
        assertThat(world.get(copy, Glider.class).tags).isEqualTo(m.tags);
    }
}
