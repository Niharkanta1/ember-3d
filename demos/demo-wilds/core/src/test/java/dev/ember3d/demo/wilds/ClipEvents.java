package dev.ember3d.demo.wilds;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Tells the events of the clips on layers in their time, as the engine does when it draws; nothing draws here. */
final class ClipEvents {

    private final World world;
    private final EventBus events;
    private final Family layers;
    private final JsonValue clips;
    private final Map<String, Float> seconds = new HashMap<>();
    private final Map<Integer, float[]> at = new HashMap<>();

    ClipEvents(World world, EventBus events) {
        this.world = world;
        this.events = events;
        layers = world.family(AnimationLayer.class);
        try {
            clips = new JsonReader().parse(Files.readString(Path.of("assets/animations/dummy.clips.json"),
                    StandardCharsets.UTF_8)).get("clips");
            lengths(Files.readAllBytes(Path.of("assets/models/dummy.glb")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** How long each clip is, from the model's file: its first chunk is JSON. */
    private void lengths(byte[] glb) {
        int size = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN).getInt(12);
        JsonValue json = new JsonReader().parse(new String(glb, 20, size, StandardCharsets.UTF_8));
        JsonValue accessors = json.get("accessors");
        for (JsonValue clip = json.get("animations").child; clip != null; clip = clip.next) {
            float longest = 0f;
            for (JsonValue each = clip.get("samplers").child; each != null; each = each.next) {
                longest = Math.max(longest, accessors.get(each.getInt("input")).get("max").getFloat(0));
            }
            seconds.put(clip.getString("name"), longest);
        }
    }

    void update(float delta) {
        IntArray all = new IntArray(layers.entities());
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            AnimationLayer layer = world.get(entity, AnimationLayer.class);
            float[] s = at.computeIfAbsent(entity, e -> new float[] {-1f, 0f});
            if (s[0] != layer.playCount()) {
                s[0] = layer.playCount();
                s[1] = 0f;
            }
            JsonValue clip = layer.clip == null ? null : clips.get(layer.clip);
            if (clip == null || s[1] < 0f) {
                continue;
            }
            float before = s[1];
            s[1] += delta * layer.speed / seconds.get(layer.clip);
            for (JsonValue v = clip.get("events").child; v != null; v = v.next) {
                if (v.getFloat("at") >= before && v.getFloat("at") < s[1]) {
                    events.publish(new AnimationEvent(entity, layer.clip, v.getString("name")));
                }
            }
            s[1] = s[1] > 1f ? -1f : s[1];
        }
    }
}
