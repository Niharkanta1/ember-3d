package dev.ember3d.terrain;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Renderer;
import java.util.List;
import java.util.Objects;

/**
 * Grows the grass of the world's terrains round the camera (F3-116), and shows far trees with their simpler model. How
 * far, how thick and how many kinds comes from {@code renderer.graphics()}. Add it once, after the camera's systems:
 *
 * <pre>{@code
 * world.addSystem(new TerrainPlantSystem(world, renderer));
 * }</pre>
 *
 * <p>It works for up to half a millisecond a frame, so grass at the edge of what is seen comes a little later when the
 * camera jumps; {@link #grow} waits for it.
 */
@PublicApi
public final class TerrainPlantSystem extends EntitySystem {

    private static final long NANOS = 500_000L;

    private final Renderer renderer;
    private final TerrainSystem terrains;
    private final Vector3 eye = new Vector3();
    private float reach;

    public TerrainPlantSystem(World world, Renderer renderer) {
        super(Phase.LATE, world.family(TerrainSystem.ChunkMark.class));
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        terrains = TerrainSystem.of(world);
    }

    @Override
    protected void begin() {
        grow(System.nanoTime() + NANOS);
    }

    @Override
    protected void process(int entity, float delta) {
    }

    /** Shows grass this far, whatever the graphics settings say, for tools; 0 goes by them again. */
    public TerrainPlantSystem reach(float metres) {
        reach = metres;
        return this;
    }

    /**
     * Grows grass that is near enough and missing, the nearest first, such as before a level is faded in.
     *
     * @param untilNanos the {@link System#nanoTime()} after which no more is begun, or {@link Long#MAX_VALUE}
     */
    public void grow(long untilNanos) {
        eye.set(renderer.camera().position);
        List<Terrain> all = terrains.terrains;
        for (int i = 0; i < all.size(); i++) {
            all.get(i).plants().show(renderer, eye, reach, untilNanos);
        }
    }
}
