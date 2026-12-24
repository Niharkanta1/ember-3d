package dev.ember3d.render;

import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.render.internal.ParamTable;
import dev.ember3d.render.internal.RenderAccess;

/** The renderer's way into {@link Material} and {@link MaterialParams} (see {@link RenderAccess}). */
final class Access implements RenderAccess.Hooks {

    @Override
    public Material newMaterial(String id, ShaderFile shader) {
        return new Material(id, shader);
    }

    @Override
    public void setShader(Material material, ShaderFile shader) {
        material.setShaderFile(shader);
    }

    @Override
    public ParamTable table(Material material) {
        return material.table;
    }

    @Override
    public ParamTable table(MaterialParams params) {
        return params.table;
    }

    @Override
    public int stateVersion(Material material) {
        return material.stateVersion();
    }

    @Override
    public void destroy(Material material) {
        material.destroyed = true;
    }

    @Override
    public int refreshes(SkyLight light) {
        return light.refreshes;
    }

    @Override
    public PostEffect newPostEffect(ShaderFile shader) {
        return new PostEffect(shader);
    }

    @Override
    public ParamTable table(PostEffect effect) {
        return effect.table;
    }

    @Override
    public ShaderFile shaderFile(PostEffect effect) {
        return effect.shaderFile();
    }

    @Override
    public void setShader(PostEffect effect, ShaderFile shader) {
        effect.setShaderFile(shader);
    }

    @Override
    public java.nio.ByteBuffer records(ModelInstances instances) {
        return instances.written();
    }
}
