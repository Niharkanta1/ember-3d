package dev.ember3d.render.internal;

import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import java.util.regex.Pattern;

/**
 * A shader as the renderer draws it (F3-011): the ID materials name, the shader file drawn (after the tier fallback)
 * and its two assembled stages, or the reason they could not be assembled. Replaced on hot reload, so compiled
 * variants of an old entry never match again.
 */
final class ShaderEntry {

    /** A parameter's picture that is read by the model's coordinates. */
    private static final Pattern LAYS = Pattern.compile("texture\\(u_\\w+, [^;]*v_texCoord0");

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

    /**
     * Whether the first pass can draw it (F3-157): it must end with {@code ember_writeColor}, which then writes the
     * direction of the surface. False too once its variant for that pass did not compile.
     */
    boolean inFirstPass;

    /** Its vertices leave the model's box, as grass in the wind does (F3-159). */
    final boolean moves;
    /** It looks the same when the vertices of several models are in one mesh: nothing depends on the model's space. */
    final boolean joins;

    /** It lays pictures of its own by the model's texture coordinates ({@code ember/surface.glsl}, F3-160). */
    final boolean laysPictures;

    ShaderEntry(String id, ShaderFile file, String compileFallback, GlslAssembler.Result vertex,
            GlslAssembler.Result fragment, String problem) {
        this.id = id;
        this.file = file;
        this.seesThrough = file.seesThrough();
        this.compileFallback = compileFallback;
        this.vertex = vertex;
        this.fragment = fragment;
        this.problem = problem;
        String v = vertex == null ? "" : vertex.text.replaceAll("//.*", "")
                .replaceAll("uniform \\w+ u_wind;", "");
        this.laysPictures = fragment != null && (fragment.text.contains("void ember_surface()")
                || fragment.text.contains("vec4 ember_groundColor()")
                || LAYS.matcher(fragment.text).find());
        this.moves = v.contains("#define EMBER_VERTEX_OFFSET") || v.contains("u_wind");
        this.joins = problem == null && !moves && !v.contains("#define EMBER_LOCAL") && !v.contains("u_worldTrans[")
                && !v.contains("u_worldTrans *") && !v.contains("(u_worldTrans)");
        this.inFirstPass = problem == null && fragment != null && !file.readsSceneDepth() && writes(fragment.text);
    }

    private static boolean writes(String glsl) {
        String call = "ember_writeColor(";
        int declared = glsl.indexOf("void " + call);
        return declared >= 0 && glsl.indexOf(call, declared + call.length() + 5) >= 0;
    }

    @Override
    public String toString() {
        return id.equals(file.id()) ? id : id + " (drawn as " + file.id() + ")";
    }
}
