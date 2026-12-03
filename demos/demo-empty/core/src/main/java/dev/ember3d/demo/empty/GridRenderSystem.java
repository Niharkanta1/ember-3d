package dev.ember3d.demo.empty;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import java.util.Locale;

/**
 * Draws every {@link ReferenceGrid} with libGDX's {@link ShapeRenderer} through the world camera, with depth testing
 * (F3-009). Demo code: the engine's 3D debug drawing comes in Phase 1. In dev mode it also logs the average frame
 * time every {@link #LOG_SECONDS} seconds.
 */
final class GridRenderSystem extends EntitySystem {

    static final float LOG_SECONDS = 5f;

    private static final Log LOG = Log.get("demo");
    private static final Color GRID = new Color(0.55f, 0.58f, 0.62f, 1f);

    private final PerspectiveCamera camera;
    private final boolean logFrameTimes;
    private final Vector3 origin = new Vector3();
    private ShapeRenderer shapes;
    private float sumSeconds;
    private int frames;

    GridRenderSystem(Family family, PerspectiveCamera camera, boolean logFrameTimes) {
        super(Phase.RENDER, family);
        this.camera = camera;
        this.logFrameTimes = logFrameTimes;
    }

    @Override
    protected void begin() {
        if (shapes == null) {
            shapes = new ShapeRenderer();
        }
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Line);
    }

    @Override
    protected void process(int entity, float delta) {
        ReferenceGrid grid = world().get(entity, ReferenceGrid.class);
        world().transforms().getWorldPosition(entity, origin);
        float half = grid.size / 2f;
        int lines = Math.max(1, Math.round(grid.size / grid.spacing));
        shapes.setColor(GRID);
        for (int i = 0; i <= lines; i++) {
            float offset = -half + i * grid.spacing;
            shapes.line(origin.x + offset, origin.y, origin.z - half, origin.x + offset, origin.y, origin.z + half);
            shapes.line(origin.x - half, origin.y, origin.z + offset, origin.x + half, origin.y, origin.z + offset);
        }
        float lift = 0.05f;   // keeps the axes clear of the grid lines they overlap (depth precision at 10+ m)
        shapes.setColor(Color.RED);
        shapes.line(origin.x, origin.y + lift, origin.z, origin.x + grid.axisLength, origin.y + lift, origin.z);
        shapes.setColor(Color.GREEN);
        shapes.line(origin.x, origin.y, origin.z, origin.x, origin.y + grid.axisLength, origin.z);
        shapes.setColor(Color.BLUE);
        shapes.line(origin.x, origin.y + lift, origin.z, origin.x, origin.y + lift, origin.z + grid.axisLength);
    }

    @Override
    protected void end() {
        shapes.end();
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        if (logFrameTimes) {
            countFrame(Gdx.graphics.getDeltaTime());
        }
    }

    private void countFrame(float seconds) {
        sumSeconds += seconds;
        frames++;
        if (sumSeconds >= LOG_SECONDS) {
            float averageMs = sumSeconds * 1000f / frames;
            LOG.info(String.format(Locale.ROOT, "frame %.1f ms avg (%d fps) over %d frames", averageMs,
                    Math.round(1000f / averageMs), frames));
            sumSeconds = 0f;
            frames = 0;
        }
    }

    /** Frees the shape renderer; called when the scene exits. */
    void dispose() {
        if (shapes != null) {
            shapes.dispose();
            shapes = null;
        }
    }
}
