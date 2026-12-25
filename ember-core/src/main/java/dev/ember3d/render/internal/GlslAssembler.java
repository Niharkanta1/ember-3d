package dev.ember3d.render.internal;

import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds one stage of a shader from GLSL files (F3-011): the engine header (stage define, precision, the
 * compatibility layer, built-in and parameter uniforms), then the file with its {@code #include "id"} lines replaced
 * by the included files, each file once. Keeps where every line came from, so driver errors name the file and line.
 * GLSL files have no {@code #version} line: gdx-gltf's prefix puts it (and the variant's defines) in front.
 */
public final class GlslAssembler {

    /** IDs starting with this are engine chunks, read from the classpath under {@code ember/shaders/}. */
    public static final String CHUNK_PREFIX = "ember/";

    /** Where header lines come from, in messages. */
    static final String HEADER = "(engine header)";

    private static final Pattern INCLUDE = Pattern.compile("^\\s*#\\s*include\\s+\"([^\"]+)\"\\s*(//.*)?$");
    private static final Pattern ANGLE_INCLUDE = Pattern.compile("^\\s*#\\s*include\\s+<.*$");
    private static final Pattern VERSION = Pattern.compile("^\\s*#\\s*version\\b.*$");
    /** "0:12" (ANGLE, Adreno, Mali; Mesa writes "0:12(5)") or "0(12)" (NVIDIA): a driver message's line. */
    private static final Pattern DRIVER_LINE = Pattern.compile("\\b\\d+(?::(\\d+)|\\((\\d+)\\))");

    /** GLSL text by ID; null when there is no such file. */
    public interface Sources {
        String text(String id);
    }

    /** A stage that failed to assemble (missing include, cycle, a #version line). */
    public static final class AssemblyException extends RuntimeException {
        AssemblyException(String message) {
            super(message);
        }
    }

    /** An assembled stage with the origin of each line. */
    public static final class Result {
        public final String text;
        private final String[] files;
        private final int[] lines;

        Result(String text, String[] files, int[] lines) {
            this.text = text;
            this.files = files;
            this.lines = lines;
        }

        /** Number of lines. */
        public int lineCount() {
            return files.length;
        }

        /** "file:line" for a 1-based line of {@link #text}, or null when out of range. */
        public String where(int line) {
            if (line < 1 || line > files.length) {
                return null;
            }
            return files[line - 1] + ":" + lines[line - 1];
        }
    }

    private GlslAssembler() {
    }

    /**
     * The engine header of a stage: the stage define, precision, the compatibility layer, the built-in uniforms and
     * one uniform {@code u_<name>} per parameter.
     */
    public static String header(boolean vertex, List<Param> params) {
        return header(vertex, params, false);
    }

    /**
     * The engine header of a stage; a post effect's fragment stage (F3-014) also gets {@code u_source},
     * {@code u_depth} and {@code u_texelSize}.
     */
    public static String header(boolean vertex, List<Param> params, boolean post) {
        return header(vertex, params, post, false);
    }

    /**
     * The engine header of a stage. Material fragment stages get {@code u_modelFlash} (F3-016, applied by
     * {@code ember_writeColor}); with {@code sceneDepth} also {@code u_sceneDepth} and {@code EMBER_SCENE_DEPTH}.
     */
    public static String header(boolean vertex, List<Param> params, boolean post, boolean sceneDepth) {
        return header(vertex, params, post, sceneDepth, false);
    }

    /**
     * As above; with {@code depthFetch} a {@code sceneDepth} fragment stage reads the depth buffer in place
     * ({@code GL_ARM_shader_framebuffer_fetch_depth_stencil}, {@code EMBER_DEPTH_FETCH}) instead of a copy.
     */
    public static String header(boolean vertex, List<Param> params, boolean post, boolean sceneDepth,
            boolean depthFetch) {
        StringBuilder b = new StringBuilder(1024);
        b.append(vertex ? "#define EMBER_VERTEX\n" : "#define EMBER_FRAGMENT\n");
        if (!vertex && !post && sceneDepth && depthFetch) {
            // before the first non-preprocessor token, as GLSL ES requires
            b.append("#extension GL_ARM_shader_framebuffer_fetch_depth_stencil : require\n"
                    + "#define EMBER_DEPTH_FETCH\n");
        }
        b.append("#ifdef GL_ES\nprecision highp float;\nprecision highp int;\n"
                + "#define LOWP lowp\n#define MED mediump\n#define HIGH highp\n"
                + "#else\n#define LOWP\n#define MED\n#define HIGH\n#endif\n");
        if (vertex) {
            b.append("#define attribute in\n#define varying out\n"
                    // the first pass and the colours are two programs that must give the same depth (F3-157)
                    + "#if defined(emberFirstPassFlag) || defined(emberOcclusionFlag)\ninvariant gl_Position;\n"
                    + "#endif\n");
        } else {
            b.append("#define varying in\nout vec4 out_FragColor;\n");
        }
        b.append("#define texture2D texture\n#define textureCube texture\n"
                + "#define texture2DLodEXT textureLod\n#define textureCubeLodEXT textureLod\n");
        b.append("uniform float u_time;\nuniform float u_deltaTime;\nuniform vec2 u_screenSize;\n"
                + "uniform vec2 u_cameraNearFar;\n");
        if (post && !vertex) {
            b.append("uniform sampler2D u_source;\nuniform sampler2D u_depth;\nuniform vec2 u_texelSize;\n");
        } else if (!vertex) {
            b.append("uniform vec4 u_modelFlash;\n");
            if (sceneDepth) {
                b.append("#define EMBER_SCENE_DEPTH\nuniform sampler2D u_sceneDepth;\n");
            }
        }
        for (Param p : params) {
            if (!post && p.name().equals("tinted") && p.type() == ParamType.FLOAT) {
                b.append("#define emberTintFlag\n");   // F3-143
            }
            b.append("uniform ").append(p.type().glsl).append(" u_").append(p.name()).append(";\n");
        }
        return b.toString();
    }

    /**
     * The header followed by {@code rootId}'s text with its includes resolved.
     *
     * @throws AssemblyException for a missing file, an include cycle, an angle-bracket include or a version line
     */
    public static Result assemble(String header, String rootId, Sources sources) {
        List<String> outFiles = new ArrayList<>();
        List<Integer> outLines = new ArrayList<>();
        StringBuilder text = new StringBuilder(16384);
        String[] headerLines = header.split("\n", -1);
        int headerCount = headerLines.length;
        if (headerCount > 0 && headerLines[headerCount - 1].isEmpty()) {
            headerCount--;
        }
        for (int i = 0; i < headerCount; i++) {
            text.append(headerLines[i]).append('\n');
            outFiles.add(HEADER);
            outLines.add(i + 1);
        }
        String root = sources.text(rootId);
        if (root == null) {
            throw new AssemblyException("GLSL file '" + rootId + "' does not exist");
        }
        Set<String> included = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        append(rootId, root, sources, included, stack, text, outFiles, outLines);
        int[] lines = new int[outLines.size()];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = outLines.get(i);
        }
        return new Result(text.toString(), outFiles.toArray(new String[0]), lines);
    }

    private static void append(String id, String source, Sources sources, Set<String> included, Deque<String> stack,
            StringBuilder text, List<String> files, List<Integer> lines) {
        included.add(id);
        stack.push(id);
        String[] split = source.replace("\r\n", "\n").split("\n", -1);
        int count = split.length;
        if (count > 0 && split[count - 1].isEmpty()) {
            count--;   // a final newline ends the last line; it does not start another
        }
        for (int i = 0; i < count; i++) {
            String line = split[i];
            Matcher m = INCLUDE.matcher(line);
            if (m.matches()) {
                String child = m.group(1);
                if (stack.contains(child)) {
                    List<String> chain = new ArrayList<>(stack);
                    java.util.Collections.reverse(chain);
                    chain.add(child);
                    throw new AssemblyException(id + ":" + (i + 1) + ": include cycle: " + String.join(" -> ", chain));
                }
                if (!included.contains(child)) {
                    String childText = sources.text(child);
                    if (childText == null) {
                        throw new AssemblyException(id + ":" + (i + 1) + ": includes '" + child
                                + "', which does not exist" + (child.startsWith(CHUNK_PREFIX)
                                ? " (engine chunks: see ember-core/src/main/resources/ember/shaders)"
                                : " (expected a glsl asset ID)"));
                    }
                    append(child, childText, sources, included, stack, text, files, lines);
                }
                text.append("// included ").append(child).append('\n');   // keeps one output line per input line
                files.add(id);
                lines.add(i + 1);
                continue;
            }
            if (ANGLE_INCLUDE.matcher(line).matches()) {
                throw new AssemblyException(id + ":" + (i + 1) + ": write includes as #include \"ember/chunk.glsl\" "
                        + "or #include \"glsl.id\", not with <>");
            }
            if (VERSION.matcher(line).matches()) {
                throw new AssemblyException(id + ":" + (i + 1) + ": GLSL files have no #version line; the engine "
                        + "adds it for each platform");
            }
            text.append(line).append('\n');
            files.add(id);
            lines.add(i + 1);
        }
        stack.pop();
    }

    /**
     * Rewrites a libGDX shader log so each driver message starts with the file and line it refers to. Lines of the
     * variant prefix (version and defines) are shown as {@code (defines)}.
     */
    public static String mapLog(String log, int prefixLines, Result vertex, Result fragment) {
        if (log == null || log.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        Result stage = null;
        for (String line : log.replace("\r\n", "\n").split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("Vertex shader")) {
                stage = vertex;
                continue;
            }
            if (trimmed.startsWith("Fragment shader")) {
                stage = fragment;
                continue;
            }
            if (trimmed.isEmpty()) {
                continue;
            }
            String where = null;
            Matcher m = DRIVER_LINE.matcher(line);
            if (stage != null && m.find()) {
                int programLine = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
                where = programLine <= prefixLines ? "(defines)" : stage.where(programLine - prefixLines);
            }
            out.append(out.length() == 0 ? "" : "\n").append(where == null ? "" : where + ": ").append(trimmed);
        }
        return out.toString();
    }

    /** The number of lines of a prefix (each define ends with a newline). */
    public static int lineCount(String prefix) {
        int n = 0;
        for (int i = 0; i < prefix.length(); i++) {
            if (prefix.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    /** An engine chunk's text from the classpath, or null. */
    public static String chunk(String id) {
        if (!id.startsWith(CHUNK_PREFIX) || id.contains("..")) {
            return null;
        }
        String path = "/ember/shaders/" + id.substring(CHUNK_PREFIX.length());
        try (InputStream in = GlslAssembler.class.getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                bytes.write(buffer, 0, read);
            }
            return bytes.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read engine shader " + path, e);
        }
    }
}
