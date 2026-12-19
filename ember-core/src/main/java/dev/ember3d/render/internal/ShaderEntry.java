package dev.ember3d.render.internal;

import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;

/**
 * A shader as the renderer draws it (F3-011): the ID materials name, the shader file drawn (after the tier fallback)
 * and its two assembled stages, or the reason they could not be assembled. Replaced on hot reload, so compiled
 * variants of an old entry never match again.
 */
final class ShaderEntry {

    /** The ID a material or the default shader names. */
    final String id;
    /** The shader drawn: the named one, or its fallback when it does not support the quality tier. */
    final ShaderFile file;
    /** The ID used when compiling fails in a release build. */
    final String compileFallback;
    final GlslAssembler.Result vertex;
    final GlslAssembler.Result fragment;
    /** Why the stages could not be assembled, or null. */
    final String problem;

    /** Whether the see-through window can open it (F3-081); kept here as it is asked for every draw. */
    final boolean seesThrough;

    ShaderEntry(String id, ShaderFile file, String compileFallback, GlslAssembler.Result vertex,
            GlslAssembler.Result fragment, String problem) {
        this.id = id;
        this.file = file;
        this.seesThrough = file.seesThrough();
        this.compileFallback = compileFallback;
        this.vertex = vertex;
        this.fragment = fragment;
        this.problem = problem;
    }

    @Override
    public String toString() {
        return id.equals(file.id()) ? id : id + " (drawn as " + file.id() + ")";
    }
}
