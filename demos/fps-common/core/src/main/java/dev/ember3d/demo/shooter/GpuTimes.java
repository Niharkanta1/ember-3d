package dev.ember3d.demo.shooter;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.BufferUtils;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * How long the graphics card works on each frame, for measured runs on a PC (F3-164): wraps the game and asks the driver
 * a few frames later, so that it waits for nothing. Needs OpenGL 3.3.
 */
public final class GpuTimes implements ApplicationListener {

    // of OpenGL 3.3; GL30 does not name them
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    private static final int BEHIND = 4;
    private static final long SETTLE_NANOS = 3_000_000_000L;

    private final ApplicationListener game;
    private final int[] queries = new int[BEHIND];
    private final float[] millis = new float[32768];
    private final IntBuffer one = BufferUtils.newIntBuffer(1);
    private long frame;
    private long from = Long.MAX_VALUE;
    private int count;

    public GpuTimes(ApplicationListener game) {
        this.game = game;
    }

    /** From now on, after a moment to settle; before it only the game runs. */
    public void begin() {
        from = System.nanoTime() + SETTLE_NANOS;
    }

    public String line() {
        if (count == 0) {
            return "graphics card: nothing measured";
        }
        float[] sorted = Arrays.copyOf(millis, count);
        Arrays.sort(sorted);
        return String.format(Locale.ROOT, "graphics card: median %.1f ms, 99%% below %.1f ms, longest %.1f ms (%s)",
                sorted[count / 2], sorted[count * 99 / 100], sorted[count - 1], Gdx.gl.glGetString(0x1F01));
    }

    @Override
    public void create() {
        game.create();
        for (int i = 0; i < BEHIND; i++) {
            one.clear();
            Gdx.gl30.glGenQueries(1, one);
            queries[i] = one.get(0);
        }
    }

    @Override
    public void render() {
        int slot = (int) (frame % BEHIND);
        if (frame >= BEHIND) {
            one.clear();
            Gdx.gl30.glGetQueryObjectuiv(queries[slot], RESULT, one);
            if (System.nanoTime() > from && count < millis.length) {
                millis[count++] = (one.get(0) & 0xffffffffL) / 1e6f;
            }
        }
        Gdx.gl30.glBeginQuery(TIME_ELAPSED, queries[slot]);
        game.render();
        Gdx.gl30.glEndQuery(TIME_ELAPSED);
        frame++;
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void pause() {
        game.pause();
    }

    @Override
    public void resume() {
        game.resume();
    }

    @Override
    public void dispose() {
        game.dispose();
    }
}
