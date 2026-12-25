package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.utils.BufferUtils;
import dev.ember3d.render.MultisampleTextures;
import java.nio.IntBuffer;

/** A colour picture with depths that has several samples of each pixel (F3-158). Desktop only. */
final class Multisampled {

    static final int TEXTURE = 0x9100;    // GL_TEXTURE_2D_MULTISAMPLE
    private static final int SAMPLES = 0x80A9;
    private static final int MOST_SAMPLES = 0x8D57;

    final int width;
    final int height;
    final int samples;
    final int framebuffer;
    /** The colours' texture, or 0 when they are in a render buffer, which can only be copied. */
    final int texture;
    private final int colors;
    private final int depths;
    private final int format;
    final boolean complete;

    /**
     * @param textures makes the colours a texture; null for a render buffer
     */
    Multisampled(int width, int height, int samples, int format, MultisampleTextures textures) {
        this.width = width;
        this.height = height;
        this.samples = samples;
        this.format = format;
        GL30 gl = Gdx.gl30;
        framebuffer = gl.glGenFramebuffer();
        gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, framebuffer);
        if (textures != null) {
            colors = 0;
            texture = gl.glGenTexture();
            gl.glActiveTexture(GL20.GL_TEXTURE0);
            gl.glBindTexture(TEXTURE, texture);
            textures.allocate(samples, format, width, height);
            gl.glBindTexture(TEXTURE, 0);
            gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0, TEXTURE, texture, 0);
        } else {
            texture = 0;
            colors = buffer(gl, format, GL20.GL_COLOR_ATTACHMENT0);
        }
        depths = buffer(gl, GL30.GL_DEPTH_COMPONENT24, GL20.GL_DEPTH_ATTACHMENT);
        complete = gl.glCheckFramebufferStatus(GL20.GL_FRAMEBUFFER) == GL20.GL_FRAMEBUFFER_COMPLETE;
    }

    private int buffer(GL30 gl, int format, int attachment) {
        int b = gl.glGenRenderbuffer();
        gl.glBindRenderbuffer(GL20.GL_RENDERBUFFER, b);
        gl.glRenderbufferStorageMultisample(GL20.GL_RENDERBUFFER, samples, format, width, height);
        gl.glBindRenderbuffer(GL20.GL_RENDERBUFFER, 0);
        gl.glFramebufferRenderbuffer(GL20.GL_FRAMEBUFFER, attachment, GL20.GL_RENDERBUFFER, b);
        return b;
    }

    boolean is(int width, int height, int samples, int format) {
        return this.width == width && this.height == height && this.samples == samples && this.format == format;
    }

    void begin() {
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, framebuffer);
        Gdx.gl.glViewport(0, 0, width, height);
    }

    /** Copies into another frame buffer of the same size, a mean of the samples for colours; leaves it bound. */
    void copy(int to, int what) {
        GL30 gl = Gdx.gl30;
        gl.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
        gl.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to);
        gl.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, what, GL20.GL_NEAREST);
        gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, to);
    }

    void dispose() {
        GL20 gl = Gdx.gl;
        gl.glDeleteFramebuffer(framebuffer);
        if (texture != 0) {
            gl.glDeleteTexture(texture);
        } else {
            gl.glDeleteRenderbuffer(colors);
        }
        gl.glDeleteRenderbuffer(depths);
    }

    private static final IntBuffer ANSWER = BufferUtils.newIntBuffer(16);

    /** Samples of a pixel in the frame buffer that is bound, 1 or more. */
    static int bound() {
        ANSWER.clear();
        Gdx.gl.glGetIntegerv(SAMPLES, ANSWER);
        return Math.max(1, ANSWER.get(0));
    }

    /** The most the graphics card can do. */
    static int most() {
        ANSWER.clear();
        Gdx.gl.glGetIntegerv(MOST_SAMPLES, ANSWER);
        return ANSWER.get(0);
    }
}
