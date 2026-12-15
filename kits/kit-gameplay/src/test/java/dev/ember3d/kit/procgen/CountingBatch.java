package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Affine2;
import com.badlogic.gdx.math.Matrix4;

/** A batch that draws nothing: it counts region draws by colour, without allocating (F3-042 widget tests). */
final class CountingBatch implements Batch {

    final Color color = new Color(1f, 1f, 1f, 1f);
    final Matrix4 projection = new Matrix4();
    final Matrix4 transform = new Matrix4();
    int draws;
    /** Draws made before the first flush; -1 when nothing flushed. */
    int drawsAtFirstFlush = -1;
    /** Packed colours of the draws, up to the array's size. */
    final float[] colours = new float[4096];

    void reset() {
        draws = 0;
        drawsAtFirstFlush = -1;
    }

    /** How many draws used this colour. */
    int drawsOf(Color c) {
        float packed = c.toFloatBits();
        int n = 0;
        for (int i = 0; i < Math.min(draws, colours.length); i++) {
            n += colours[i] == packed ? 1 : 0;
        }
        return n;
    }

    private void count() {
        if (draws < colours.length) {
            colours[draws] = color.toFloatBits();
        }
        draws++;
    }

    @Override public void begin() { }
    @Override public void end() { }
    @Override public void setColor(Color tint) { color.set(tint); }
    @Override public void setColor(float r, float g, float b, float a) { color.set(r, g, b, a); }
    @Override public Color getColor() { return color; }
    @Override public void setPackedColor(float packedColor) { Color.abgr8888ToColor(color, packedColor); }
    @Override public float getPackedColor() { return color.toFloatBits(); }
    @Override public void draw(Texture texture, float x, float y, float originX, float originY, float width,
            float height, float scaleX, float scaleY, float rotation, int srcX, int srcY, int srcWidth,
            int srcHeight, boolean flipX, boolean flipY) { count(); }
    @Override public void draw(Texture texture, float x, float y, float width, float height, int srcX, int srcY,
            int srcWidth, int srcHeight, boolean flipX, boolean flipY) { count(); }
    @Override public void draw(Texture texture, float x, float y, int srcX, int srcY, int srcWidth, int srcHeight) {
        count();
    }
    @Override public void draw(Texture texture, float x, float y, float width, float height, float u, float v,
            float u2, float v2) { count(); }
    @Override public void draw(Texture texture, float x, float y) { count(); }
    @Override public void draw(Texture texture, float x, float y, float width, float height) { count(); }
    @Override public void draw(Texture texture, float[] spriteVertices, int offset, int count) { count(); }
    @Override public void draw(TextureRegion region, float x, float y) { count(); }
    @Override public void draw(TextureRegion region, float x, float y, float width, float height) { count(); }
    @Override public void draw(TextureRegion region, float x, float y, float originX, float originY, float width,
            float height, float scaleX, float scaleY, float rotation) { count(); }
    @Override public void draw(TextureRegion region, float x, float y, float originX, float originY, float width,
            float height, float scaleX, float scaleY, float rotation, boolean clockwise) { count(); }
    @Override public void draw(TextureRegion region, float width, float height, Affine2 transform) { count(); }
    @Override public void flush() { drawsAtFirstFlush = drawsAtFirstFlush < 0 ? draws : drawsAtFirstFlush; }
    @Override public void disableBlending() { }
    @Override public void enableBlending() { }
    @Override public void setBlendFunction(int srcFunc, int dstFunc) { }
    @Override public void setBlendFunctionSeparate(int srcFuncColor, int dstFuncColor, int srcFuncAlpha,
            int dstFuncAlpha) { }
    @Override public int getBlendSrcFunc() { return 0; }
    @Override public int getBlendDstFunc() { return 0; }
    @Override public int getBlendSrcFuncAlpha() { return 0; }
    @Override public int getBlendDstFuncAlpha() { return 0; }
    @Override public Matrix4 getProjectionMatrix() { return projection; }
    @Override public Matrix4 getTransformMatrix() { return transform; }
    @Override public void setProjectionMatrix(Matrix4 projection) { this.projection.set(projection); }
    @Override public void setTransformMatrix(Matrix4 transform) { this.transform.set(transform); }
    @Override public void setShader(ShaderProgram shader) { }
    @Override public ShaderProgram getShader() { return null; }
    @Override public boolean isBlendingEnabled() { return true; }
    @Override public boolean isDrawing() { return true; }
    @Override public void dispose() { }
}
