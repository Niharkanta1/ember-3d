package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What each node of a graph gives, as small pictures (F3-119). One shader has all nodes and shows the one it is asked
 * for, so a graph costs one compilation. The last good one stays while the graph has a mistake.
 */
final class NodePictures {

    private static final Log LOG = Log.get("editor");
    private static final int SIZE = 1024;
    private static final int CELL = 96;
    private static final int IN_ROW = SIZE / CELL;
    static final int MOST = IN_ROW * IN_ROW;
    private static final Pattern INCLUDE = Pattern.compile("(?m)^#include \"(ember/[a-z_]+\\.glsl)\"$");
    private static final String VERTEX = "#version 330\nin vec2 a_position;\nout vec2 v_uv;\nvoid main()\n{\n"
            + "\tv_uv = a_position * 0.5 + 0.5;\n\tgl_Position = vec4(a_position, 0.0, 1.0);\n}\n";
    private static final String HEADER = "#version 330\n#define texture2D texture\nin vec2 v_uv;\n"
            + "out vec4 out_FragColor;\nuniform float u_time;\nuniform float u_deltaTime;\nuniform vec2 u_screenSize;\n"
            + "uniform int u_show;\n#define u_texelSize vec2(1.0 / 96.0)\n"   // for Code: a scene of one disc
            + "float ember_sceneDistance(vec2 uv)\n{\n\treturn 5.0 + 15.0 * step(0.3, length(uv - 0.5));\n}\n";

    private final Assets assets;
    private final int[] cells = new int[MOST];   // the node in each
    private ShaderProgram program;
    private GraphCompiler.Pictures pictures;
    private int count;
    private Mesh mesh;
    private FrameBuffer buffer;
    private Texture white;

    NodePictures(Assets assets) {
        this.assets = assets;
    }

    /** What a phone's GLSL has against the nodes, which is stricter; blank when nothing. */
    static String onPhones(GraphCompiler.Pictures made) {
        String version = "#version 300 es\nprecision highp float;\nprecision highp int;\n";
        ShaderProgram program = new ShaderProgram(VERTEX.replace("#version 330\n", version),
                (head(made) + included(made.fragment())).replace("#version 330\n", version));
        String out = program.isCompiled() ? "" : program.getLog();
        program.dispose();
        return out;
    }

    private static String head(GraphCompiler.Pictures of) {
        StringBuilder head = new StringBuilder(HEADER);
        of.params().forEach((name, node) -> head.append("uniform ").append(switch (node.type()) {
            case "param.color" -> "vec4";
            case "param.vector" -> "vec2";
            case "param.texture" -> "sampler2D";
            default -> "float";
        }).append(" u_").append(name).append(";\n"));
        return head.toString();
    }

    /** Takes over another graph. */
    void show(GraphCompiler.Pictures next) {
        if (pictures != null && pictures.fragment().equals(next.fragment())
                && pictures.shown().equals(next.shown())) {
            pictures = next;   // only values of settings, which are uniforms
            return;
        }
        ShaderProgram made = new ShaderProgram(VERTEX, head(next) + included(next.fragment()));
        if (!made.isCompiled()) {   // the shader's own compilation says what is wrong
            LOG.debug("Pictures of the nodes: " + made.getLog());
            made.dispose();
            return;
        }
        if (program != null) {
            program.dispose();
        }
        program = made;
        pictures = next;
        count = 0;
        for (int node : next.shown().keySet()) {
            if (count < MOST) {
                cells[count++] = node;
            }
        }
    }

    private static String included(String glsl) {
        Matcher m = INCLUDE.matcher(glsl);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String path = "/ember/shaders/" + m.group(1).substring("ember/".length());
            try (InputStream in = NodePictures.class.getResourceAsStream(path)) {
                m.appendReplacement(out, Matcher.quoteReplacement(new String(in.readAllBytes(),
                        StandardCharsets.UTF_8)));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read " + path, e);
            }
        }
        return m.appendTail(out).toString();
    }

    /** Draws them all. Before the world is drawn: it leaves the window's own buffer and viewport. */
    void draw(float seconds) {
        if (program == null || count == 0) {
            return;
        }
        if (mesh == null) {
            mesh = new Mesh(true, 3, 0, new VertexAttribute(com.badlogic.gdx.graphics.VertexAttributes.Usage.Position,
                    2, "a_position"));
            mesh.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, SIZE, SIZE, false);
            Pixmap one = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            one.setColor(1f, 1f, 1f, 1f);
            one.fill();
            white = new Texture(one);
            one.dispose();
        }
        buffer.begin();
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_CULL_FACE);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        program.bind();
        set("u_time", seconds);
        if (program.hasUniform("u_screenSize")) {
            program.setUniformf("u_screenSize", 1920f, 1080f);
        }
        int unit = 0;
        for (Map.Entry<String, ShaderGraph.Node> each : pictures.params().entrySet()) {
            unit = param(each.getKey(), each.getValue(), unit);
        }
        for (int i = 0; i < count; i++) {
            Gdx.gl.glViewport(i % IN_ROW * CELL, i / IN_ROW * CELL, CELL, CELL);
            program.setUniformi("u_show", cells[i]);
            mesh.render(program, GL20.GL_TRIANGLES);
        }
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        buffer.end();
    }

    private void set(String name, float value) {
        if (program.hasUniform(name)) {
            program.setUniformf(name, value);
        }
    }

    private int param(String name, ShaderGraph.Node node, int unit) {
        String uniform = "u_" + name;
        if (!program.hasUniform(uniform)) {
            return unit;
        }
        List<Float> v = node.values().get("value");
        switch (node.type()) {
            case "param.color" -> {
                List<Float> a = node.values().get("alpha");
                program.setUniformf(uniform, v == null ? 1f : v.get(0), v == null ? 1f : v.get(1),
                        v == null ? 1f : v.get(2), a == null ? 1f : a.get(0));
            }
            case "param.vector" -> program.setUniformf(uniform, v == null ? 0f : v.get(0), v == null ? 0f : v.get(1));
            case "param.texture" -> {
                String id = node.word("texture");
                Texture texture = !id.isEmpty() && assets.contains(id) && assets.isLoaded(id)
                        && "texture".equals(assets.type(id)) ? assets.get(id, Texture.class) : white;
                texture.bind(unit);
                program.setUniformi(uniform, unit);
                return unit + 1;
            }
            default -> program.setUniformf(uniform, v == null ? 1f : v.get(0));
        }
        return unit;
    }

    /** The picture of all, for ImGui; 0 while there is none. */
    int texture() {
        return buffer == null ? 0 : buffer.getColorBufferTexture().getTextureObjectHandle();
    }

    /** Where a node's picture is in it: left, lower, right, upper, 0 to 1; false when it has none. */
    boolean place(int node, float[] out) {
        for (int i = 0; buffer != null && i < count; i++) {
            if (cells[i] == node) {
                out[0] = i % IN_ROW * CELL / (float) SIZE;
                out[1] = i / IN_ROW * CELL / (float) SIZE;
                out[2] = out[0] + CELL / (float) SIZE;
                out[3] = out[1] + CELL / (float) SIZE;
                return true;
            }
        }
        return false;
    }

    void dispose() {
        if (program != null) {
            program.dispose();
        }
        if (mesh != null) {
            mesh.dispose();
            buffer.dispose();
            white.dispose();
        }
        program = null;
        mesh = null;
        buffer = null;
    }
}
