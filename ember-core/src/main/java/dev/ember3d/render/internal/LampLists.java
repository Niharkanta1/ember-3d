package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.GLTexture;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import java.nio.Buffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Hands the lamps of a view and the lists of its {@link LightBlocks} to the shaders of the semirealistic tier (F3-156):
 * two textures, filled anew for each view, as OpenGL 3.3 has no storage buffers. {@code ember/lamps.glsl} reads them.
 * {@code LOW_POLY} has {@link #FEW} lamps at most (F3-167). There a block's list is one number with a bit for each
 * lamp, and the lamps are uniforms, as a phone takes long to read textures in a loop.
 */
final class LampLists implements Disposable {

    /** The most lamps of a view on {@code LOW_POLY}. */
    static final int FEW = 32;
    private static final int WIDTH = 1024;
    private static final int BLOCK_ROWS = (LightBlocks.COUNT + WIDTH - 1) / WIDTH;
    private static final int LIST_ROWS = LightBlocks.ENTRIES / 4 / WIDTH;
    private static final int LAMP_TEXELS = LightBlocks.FLOATS / 4;
    private static final Log LOG = Log.get("render");

    final LightBlocks blocks = new LightBlocks();
    /** The graphics level's limit of lamps in a view. */
    int levelMost = LightBlocks.MOST;
    /** The game's, from {@code Lighting.mostLights}. */
    int most = LightBlocks.MOST;
    private boolean told;
    private final boolean few;
    private final float[] fewPlaces;
    private final float[] fewColors;

    private Numbers lists;
    private Numbers lamps;
    private final IntBuffer blockNumbers = BufferUtils.newIntBuffer(BLOCK_ROWS * WIDTH);
    private final IntBuffer listNumbers = BufferUtils.newIntBuffer(LIST_ROWS * WIDTH);
    private final FloatBuffer lampNumbers = BufferUtils.newFloatBuffer(LightBlocks.MOST * LightBlocks.FLOATS);

    LampLists(boolean few) {
        this.few = few;
        fewPlaces = few ? new float[FEW * 4] : null;
        fewColors = few ? new float[FEW * 4] : null;
    }

    /** A texture of plain numbers, read by their place. Not kept over a lost context. */
    private static final class Numbers extends GLTexture {
        private final int width;
        private final int height;
        private final int format;
        private final int type;

        Numbers(int inside, int width, int height, int format, int type) {
            super(GL20.GL_TEXTURE_2D);
            this.width = width;
            this.height = height;
            this.format = format;
            this.type = type;
            bind();
            Gdx.gl.glTexImage2D(glTarget, 0, inside, width, height, 0, format, type, null);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_NEAREST);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_NEAREST);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_S, GL20.GL_CLAMP_TO_EDGE);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_T, GL20.GL_CLAMP_TO_EDGE);
        }

        void fill(int row, int rows, Buffer numbers) {
            if (rows > 0) {
                bind();
                Gdx.gl.glTexSubImage2D(glTarget, 0, 0, row, width, rows, format, type, numbers);
            }
        }

        @Override
        public int getWidth() {
            return width;
        }

        @Override
        public int getHeight() {
            return height;
        }

        @Override
        public int getDepth() {
            return 0;
        }

        @Override
        public boolean isManaged() {
            return false;
        }

        @Override
        protected void reload() {
            throw new UnsupportedOperationException("Lists of lamps are made anew, not loaded");
        }
    }

    void begin(Camera camera) {
        blocks.begin(camera);
    }

    /** Makes the lists of the lamps offered to {@link #blocks} and uploads them; before the view's first draw. */
    void finish(boolean devMode) {
        blocks.finish(Math.min(Math.min(most, levelMost), few ? FEW : LightBlocks.MOST));
        if (blocks.dropped > 0 && devMode && !told) {
            told = true;
            LOG.warn("There are " + (blocks.count + blocks.dropped) + " lamps in the view, but room for "
                    + blocks.count + " (Lighting.mostLights, GraphicsSettings.mostLights): the weakest do not shine. "
                    + "This is said once");
        }
        create();
        blockNumbers.clear();
        if (few) {
            for (int i = 0; i < LightBlocks.COUNT; i++) {
                blockNumbers.put(blocks.mask(i));
            }
            blockNumbers.clear();
            lists.fill(0, BLOCK_ROWS, blockNumbers);
            for (int i = 0; i < blocks.count; i++) {
                int from = i * LightBlocks.FLOATS;
                System.arraycopy(blocks.lamps, from, fewPlaces, i * 4, 4);
                System.arraycopy(blocks.lamps, from + 4, fewColors, i * 4, 4);
                if (blocks.lamps[from + 8] != 0f || blocks.lamps[from + 9] != 0f || blocks.lamps[from + 10] != 0f) {
                    fewPlaces[i * 4 + 3] = -fewPlaces[i * 4 + 3];   // only a spot light's cone is read
                }
            }
        } else {
            blockNumbers.put(blocks.blocks, 0, LightBlocks.COUNT).clear();
            lists.fill(0, BLOCK_ROWS, blockNumbers);
            int numbers = (blocks.entryCount + 3) / 4;
            listNumbers.clear();
            listNumbers.put(blocks.entries, 0, numbers).clear();
            lists.fill(BLOCK_ROWS, (numbers + WIDTH - 1) / WIDTH, listNumbers);
        }
        lampNumbers.clear();
        lampNumbers.put(blocks.lamps, 0, blocks.count * LightBlocks.FLOATS).clear();
        lamps.fill(0, blocks.count, lampNumbers);
    }

    private void create() {
        if (lists == null) {
            lists = new Numbers(GL30.GL_R32UI, WIDTH, BLOCK_ROWS + LIST_ROWS, GL30.GL_RED_INTEGER,
                    GL20.GL_UNSIGNED_INT);
            lamps = new Numbers(GL30.GL_RGBA32F, LAMP_TEXELS, LightBlocks.MOST, GL20.GL_RGBA, GL20.GL_FLOAT);
        }
    }

    /** Where a shader has what this class gives it. */
    static final class Places {
        private final int lists;
        private final int lamps;
        private final int view;
        private final int slices;
        private final int places;
        private final int colors;

        Places(ShaderProgram program) {
            lists = program.fetchUniformLocation("u_emberLampLists", false);
            lamps = program.fetchUniformLocation("u_emberLampData", false);
            view = program.fetchUniformLocation("u_emberLampView", false);
            places = program.fetchUniformLocation("u_emberLampPlace[0]", false);
            colors = program.fetchUniformLocation("u_emberLampColor[0]", false);
            slices = program.fetchUniformLocation("u_emberLampSlices", false);
        }
    }

    /** What is the same for all that a shader draws in a view. */
    void begin(ShaderProgram program, Places p) {
        if (p.view >= 0) {
            program.setUniformMatrix(p.view, blocks.view);
            program.setUniformf(p.slices, blocks.slices);
        }
        if (few && p.places >= 0 && blocks.count > 0) {
            Gdx.gl.glUniform4fv(p.places, blocks.count, fewPlaces, 0);
            Gdx.gl.glUniform4fv(p.colors, blocks.count, fewColors, 0);
        }
    }

    /** The textures, whose units change from draw to draw. */
    void set(ShaderProgram program, Places p, RenderContext context) {
        if (p.lists >= 0 && lists != null) {
            program.setUniformi(p.lists, context.textureBinder.bind(lists));
            program.setUniformi(p.lamps, context.textureBinder.bind(lamps));
        }
    }

    @Override
    public void dispose() {
        if (lists != null) {
            lists.dispose();
            lamps.dispose();
            lists = null;
            lamps = null;
        }
    }
}
