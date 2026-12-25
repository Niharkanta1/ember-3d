package dev.ember3d.spike.s314;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** The spike's shaders, with a define for each part. */
final class Shaders {

    static final int LAMPS = 32;

    static final String SURFACE_VERT = """
            in vec3 a_position; in vec3 a_normal; in vec4 a_color; in vec4 a_near;
            uniform mat4 u_viewProj, u_sunProj, u_lampProj;
            flat out vec4 v_color; flat out vec4 v_near;
            out vec3 v_place; out vec3 v_normal; out vec4 v_sun; out vec4 v_lamp;
            void main() {
                vec4 p = vec4(a_position, 1.0);
                v_place = p.xyz; v_normal = a_normal; v_color = a_color; v_near = a_near;
                v_sun = u_sunProj * p; v_lamp = u_lampProj * p;
                gl_Position = u_viewProj * p;
            }""";

    static final String SURFACE_FRAG = """
            flat in vec4 v_color; flat in vec4 v_near; uniform vec3 u_eye; uniform vec3 u_sunWay;
            uniform vec4 u_lamps[LAMPS]; uniform vec4 u_lights[LAMPS];
            uniform sampler2DShadow u_sunMap;
            #ifdef LAMP_SHADOW
            uniform sampler2DShadow u_lampMap;
            #endif
            #ifdef LISTS
            uniform sampler2D u_lists;
            #endif
            #ifdef SKY
            uniform samplerCube u_sky;
            #endif
            in vec3 v_place; in vec3 v_normal; in vec4 v_sun; in vec4 v_lamp;
            out vec4 color;
            vec3 lamp(int i, vec3 n) {
                vec3 to = u_lamps[i].xyz - v_place;
                float d2 = dot(to, to);
                float share = clamp(1.0 - d2 / (u_lamps[i].w * u_lamps[i].w), 0.0, 1.0);
                float lit = smoothstep(0.0, 0.25, dot(n, to) * inversesqrt(d2));
                #ifdef LAMP_SHADOW
                if (i == 0) { vec3 s = v_lamp.xyz / v_lamp.w * 0.5 + 0.5; lit *= texture(u_lampMap, vec3(s.xy, s.z - 0.002)); }
                #endif
                return u_lights[i].rgb * (lit * share * share);
            }
            void main() {
                vec3 n = normalize(v_normal);
                vec3 s = v_sun.xyz * 0.5 + 0.5;
                float sun = texture(u_sunMap, vec3(s.xy, s.z - 0.003));
                vec3 light = vec3(0.09, 0.12, 0.2) * (sun * smoothstep(0.0, 0.3, dot(n, -u_sunWay)));
                #ifdef SKY
                light += textureLod(u_sky, n, 4.0).rgb * 0.35;
                #else
                light += mix(vec3(0.02, 0.018, 0.02), vec3(0.03, 0.036, 0.06), n.y * 0.5 + 0.5);
                #endif
                #ifdef LISTS
                vec2 tile = clamp((v_place.xz + 32.0) / 64.0, 0.0, 0.999);
                for (int part = 0; part < 2; part++) {
                    vec4 four = texelFetch(u_lists, ivec2(int(tile.x * 32.0) * 2 + part, int(tile.y * 32.0)), 0) * 255.0;
                    for (int k = 0; k < 4; k++) { int i = int(four[k] + 0.5); if (i < LAMPS) { light += lamp(i, n); } }
                }
                #else
                for (int k = 0; k < 4; k++) { light += lamp(int(v_near[k] + 0.5), n); }
                #endif
                vec3 c = v_color.rgb * light + v_color.rgb * v_color.a;
                #ifdef SKY
                vec3 back = reflect(normalize(v_place - u_eye), n);
                c += textureLod(u_sky, back, 2.0).rgb * 0.12;
                #endif
                #ifdef TONE
                c *= 1.35;
                c = clamp(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0);
                #endif
                color = vec4(c, 1.0);
            }""";

    static final String DEPTH_VERT = """
            in vec3 a_position; uniform mat4 u_viewProj;
            void main() { gl_Position = u_viewProj * vec4(a_position, 1.0); }""";
    static final String DEPTH_FRAG = "void main() { }";

    static final String SCREEN_VERT = """
            in vec2 a_position; out vec2 v_uv;
            void main() { v_uv = a_position * 0.5 + 0.5; gl_Position = vec4(a_position, 0.0, 1.0); }""";

    static final String BRIGHT_FRAG = """
            uniform sampler2D u_picture; in vec2 v_uv; out vec4 color;
            void main() { vec3 c = texture(u_picture, v_uv).rgb; color = vec4(max(c - 0.75, 0.0) * 1.5, 1.0); }""";

    static final String BLUR_FRAG = """
            uniform sampler2D u_picture; uniform vec2 u_step; in vec2 v_uv; out vec4 color;
            void main() {
                vec3 c = texture(u_picture, v_uv).rgb * 0.227;
                c += (texture(u_picture, v_uv + u_step * 1.385).rgb + texture(u_picture, v_uv - u_step * 1.385).rgb) * 0.316;
                c += (texture(u_picture, v_uv + u_step * 3.231).rgb + texture(u_picture, v_uv - u_step * 3.231).rgb) * 0.070;
                color = vec4(c, 1.0);
            }""";

    static final String FOG_FRAG = """
            uniform sampler2D u_depth; uniform mat4 u_back; uniform mat4 u_sunProj; uniform vec3 u_eye;
            uniform vec4 u_lamps[LAMPS]; uniform vec4 u_lights[LAMPS]; uniform sampler2DShadow u_sunMap;
            in vec2 v_uv; out vec4 color;
            void main() {
                vec4 p = u_back * vec4(vec3(v_uv, texture(u_depth, v_uv).r) * 2.0 - 1.0, 1.0);
                vec3 way = p.xyz / p.w - u_eye; float far = length(way); way /= far;
                vec3 c = vec3(0.0);
                #ifdef FOG_STEPS
                float begin = max(0.0, (6.0 - u_eye.y) / min(way.y, -0.01));
                float each = (far - begin) / 8.0;
                float at = begin + each * fract(52.98 * fract(dot(gl_FragCoord.xy, vec2(0.0671, 0.00584))));
                for (int i = 0; i < 8; i++) {
                    vec3 q = u_eye + way * at;
                    vec3 s = (u_sunProj * vec4(q, 1.0)).xyz * 0.5 + 0.5;
                    vec3 here = vec3(0.0012, 0.0016, 0.003) * texture(u_sunMap, s);
                    for (int k = 0; k < 8; k++) {
                        vec3 to = u_lamps[k].xyz - q; float d2 = dot(to, to);
                        here += u_lights[k].rgb * 0.05 / (0.3 + d2);
                    }
                    c += here * each; at += each;
                }
                #else
                for (int k = 0; k < 8; k++) {
                    vec3 q = u_eye - u_lamps[k].xyz; float b = dot(way, q);
                    float s = inversesqrt(max(dot(q, q) - b * b, 0.02));
                    c += u_lights[k].rgb * (0.05 * s * (atan((far + b) * s) - atan(b * s)));
                }
                c += vec3(0.02, 0.026, 0.045) * (1.0 - exp(-far * 0.02));
                #endif
                color = vec4(c, 1.0);
            }""";

    static final String LAST_FRAG = """
            uniform sampler2D u_picture; uniform sampler2D u_bloom;
            #ifdef FOG_ANY
            uniform sampler2D u_fog;
            #endif
            #ifdef TABLE
            uniform sampler2D u_table;
            #endif
            in vec2 v_uv; out vec4 color;
            void main() {
                vec3 c = texture(u_picture, v_uv).rgb + texture(u_bloom, v_uv).rgb;
                #ifdef FOG_ANY
                c += texture(u_fog, v_uv).rgb;
                #endif
                c = clamp(c, 0.0, 1.0);
                #ifdef TABLE
                float b = c.b * 31.0; float slice = floor(b);
                vec2 at = vec2((c.r * 31.0 + 0.5) / 1024.0, (c.g * 31.0 + 0.5) / 32.0);
                c = mix(texture(u_table, at + vec2(slice / 32.0, 0.0)).rgb,
                        texture(u_table, at + vec2(min(slice + 1.0, 31.0) / 32.0, 0.0)).rgb, b - slice);
                #endif
                color = vec4(sqrt(c), 1.0);
            }""";

    private Shaders() {
    }

    static ShaderProgram make(String vert, String frag, Part part) {
        boolean phone = Gdx.app.getType() == Application.ApplicationType.Android;
        StringBuilder head = new StringBuilder(phone ? "#version 300 es\nprecision highp float;\nprecision highp int;\n"
                + "precision highp sampler2DShadow;\nprecision highp sampler2D;\n" : "#version 330 core\n");
        head.append("#define LAMPS ").append(LAMPS).append('\n');
        for (Part p : Part.values()) {
            if (part != null && part.has(p) && p != Part.BASE && p != Part.TOGETHER) {
                head.append("#define ").append(p.name()).append('\n');
            }
        }
        if (part != null && (part.has(Part.FOG) || part.has(Part.FOG_STEPS))) {
            head.append("#define FOG_ANY\n");
        }
        ShaderProgram out = new ShaderProgram(head + vert, head + frag);
        if (!out.isCompiled()) {
            throw new IllegalStateException(out.getLog() + "\n" + frag);
        }
        return out;
    }
}
