package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.BufferUtils;
import java.nio.Buffer;
import java.nio.IntBuffer;

/**
 * Measures what the post effects of an environment take on the graphics card (F3-124), for the editor on a desktop.
 * The answers come some frames later; nothing waits for them, and the next round starts when all are there.
 */
final class GpuTimes {

    // of OpenGL 3.3; GL30 does not name them
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int RESULT = 0x8866;
    private static final int RESULT_AVAILABLE = 0x8867;

    private final IntBuffer names = BufferUtils.newIntBuffer(EnvironmentFile.MAX_POST);
    private final IntBuffer answer = BufferUtils.newIntBuffer(1);
    private final int[] entries = new int[EnvironmentFile.MAX_POST];
    private int asked;

    GpuTimes() {
        Gdx.gl30.glGenQueries(names.capacity(), names);
    }

    /** Hands over a finished round; whether a new one can start. */
    boolean begin(EnvironmentStage environment) {
        if (asked > 0) {
            if (ask(asked - 1, RESULT_AVAILABLE) == 0) {
                return false;
            }
            for (int i = 0; i < asked; i++) {
                environment.measured(entries[i], (ask(i, RESULT) & 0xffffffffL) / 1e6f);
            }
            asked = 0;
        }
        return true;
    }

    private int ask(int i, int what) {
        Gdx.gl30.glGetQueryObjectuiv(names.get(i), what, answer);
        return answer.get(0);
    }

    /** What is drawn until {@link #stop} is this entry of the list; false when there is no room for it. */
    boolean start(int entry) {
        if (entry < 0 || asked == entries.length) {
            return false;
        }
        entries[asked] = entry;
        Gdx.gl30.glBeginQuery(TIME_ELAPSED, names.get(asked++));
        return true;
    }

    void stop() {
        Gdx.gl30.glEndQuery(TIME_ELAPSED);
    }

    void dispose() {
        ((Buffer) names).clear();   // making them left the desktop's position at the end
        Gdx.gl30.glDeleteQueries(names.capacity(), names);
    }
}
