package dev.ember3d.audio;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Plays every {@link SoundEmitter} (F3-032), in {@code UPDATE}: a tethered {@link Audio#loopAt loop} at the entity's
 * world position, moved every frame. The loop stops when {@code playing} turns false or the sound changes, and by its
 * tether within a frame of the entity being destroyed or its world cleared (or while its scene does not run). A loop
 * stopped from outside starts again.
 */
@PublicApi
public final class SoundEmitterSystem extends EntitySystem {

    private final Audio audio;
    private final Vector3 position = new Vector3();

    public SoundEmitterSystem(World world, Audio audio) {
        super(Phase.UPDATE, world.family(SoundEmitter.class, Transform.class));
        this.audio = Objects.requireNonNull(audio, "audio");
    }

    @Override
    protected void process(int entity, float delta) {
        SoundEmitter e = world().get(entity, SoundEmitter.class);
        boolean running = e.instance != -1 && audio.isLooping(e.instance);
        if (running && (!e.playing || !Objects.equals(e.sound, e.started))) {
            audio.stop(e.instance);
            running = false;
        }
        if (!running) {
            e.instance = -1;
            e.started = null;
        }
        if (!e.playing || e.sound == null) {
            return;
        }
        world().transforms().getWorldPosition(entity, position);
        if (running) {
            audio.setSoundPosition(e.instance, position.x, position.y, position.z);
            audio.setLoop(e.instance, e.volume, e.pitch);
            return;
        }
        e.instance = audio.loopAt(e.sound, position.x, position.y, position.z, e.volume, e.pitch);
        if (e.instance != -1) {
            e.started = e.sound;
            audio.tether(e.instance);
        }
    }
}
