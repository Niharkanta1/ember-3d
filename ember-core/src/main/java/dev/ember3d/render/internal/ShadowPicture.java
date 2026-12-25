package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.GLTexture;
import com.badlogic.gdx.utils.BufferUtils;
import java.nio.IntBuffer;

/** A picture of depths that shadows are read from, in squares of its own (F3-155). Not kept over a lost context. */
final class ShadowPicture extends GLTexture {

    private final int width;
    private final int height;
    private int buffer;

    ShadowPicture(int width, int height) {
        super(GL20.GL_TEXTURE_2D);
        this.width = width;
        this.height = height;
        bind();
        Gdx.gl.glTexImage2D(glTarget, 0, GL30.GL_DEPTH_COMPONENT24, width, height, 0, GL20.GL_DEPTH_COMPONENT,
                GL20.GL_UNSIGNED_INT, null);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_NEAREST);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_NEAREST);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_S, GL20.GL_CLAMP_TO_EDGE);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_T, GL20.GL_CLAMP_TO_EDGE);
        buffer = Gdx.gl.glGenFramebuffer();
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
        Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_DEPTH_ATTACHMENT, glTarget,
                getTextureObjectHandle(), 0);
        IntBuffer none = BufferUtils.newIntBuffer(1);
        none.put(0, GL20.GL_NONE);
        Gdx.gl30.glDrawBuffers(1, none);
        Gdx.gl30.glReadBuffer(GL20.GL_NONE);
        int status = Gdx.gl.glCheckFramebufferStatus(GL20.GL_FRAMEBUFFER);
        if (status != GL20.GL_FRAMEBUFFER_COMPLETE) {
            dispose();
            throw new IllegalStateException("no frame buffer of " + width + " x " + height + " depths: " + status);
        }
    }

    /** Draws go into a pass's square from now on, which is emptied. Its outermost points stay empty. */
    void begin(ShadowPass pass) {
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
        Gdx.gl.glViewport(pass.x, pass.y, pass.size, pass.size);
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glScissor(pass.x, pass.y, pass.size, pass.size);
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glClearDepthf(1f);
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glScissor(pass.x + 1, pass.y + 1, pass.size - 2, pass.size - 2);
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
        throw new UnsupportedOperationException("Shadow pictures are drawn anew, not loaded");
    }

    @Override
    public void dispose() {
        super.dispose();
        if (buffer != 0) {
            Gdx.gl.glDeleteFramebuffer(buffer);
            buffer = 0;
        }
    }
}
