package dev.ember3d.spike.s306;

/** The spike's shaders. All ways of lighting share the material, the lamps, the sun and the light from around. */
final class Glsl {

    static final String VERTEX = """
            in vec3 a_position; in vec3 a_normal; in vec2 a_texCoord0; in vec4 a_tangent;
            #ifdef SKINNED
            in vec4 a_bones; in vec4 a_weights;
            uniform mat4 u_bones[24];
            #endif
            uniform mat4 u_projView; uniform mat4 u_world;
            out vec3 v_pos; out vec3 v_normal; out vec4 v_tangent; out vec2 v_uv;
            invariant gl_Position;
            void main() {
                mat4 m = u_world;
            #ifdef SKINNED
                m = u_world * (u_bones[int(a_bones.x)] * a_weights.x + u_bones[int(a_bones.y)] * a_weights.y
                    + u_bones[int(a_bones.z)] * a_weights.z + u_bones[int(a_bones.w)] * a_weights.w);
            #endif
                vec4 p = m * vec4(a_position, 1.0);
                v_pos = p.xyz; v_normal = mat3(m) * a_normal; v_uv = a_texCoord0;
                v_tangent = vec4(mat3(m) * a_tangent.xyz, a_tangent.w);
                gl_Position = u_projView * p;
            }
            """;

    static final String DEPTH = "void main() { }\n";

    static final String NORMALS = """
            in vec3 v_normal;
            layout(location = 0) out vec4 o;
            void main() { o = vec4(normalize(v_normal) * 0.5 + 0.5, 1.0); }
            """;

    private static final String MATERIAL = """
            in vec3 v_pos; in vec3 v_normal; in vec4 v_tangent; in vec2 v_uv;
            uniform sampler2D u_albedo; uniform sampler2D u_normalMap; uniform sampler2D u_orm; uniform vec4 u_tint;
            void material(out vec3 albedo, out vec3 n, out vec3 orm) {
                albedo = pow(texture(u_albedo, v_uv).rgb, vec3(2.2)) * u_tint.rgb;
                orm = texture(u_orm, v_uv).rgb;
                orm.g = clamp(orm.g, 0.05, 1.0);
                vec3 g = normalize(v_normal), t = normalize(v_tangent.xyz - g * dot(g, v_tangent.xyz));
                vec3 m = texture(u_normalMap, v_uv).xyz * 2.0 - 1.0;
                n = normalize(t * m.x + cross(g, t) * v_tangent.w * m.y + g * m.z);
            }
            """;

    static final String LIGHT = """
            uniform vec3 u_eye; uniform vec3 u_forward; uniform vec3 u_sunDir; uniform vec3 u_sunColor;
            uniform mat4 u_cascades[4]; uniform vec4 u_splits; uniform vec4 u_texels;
            uniform sampler2DArrayShadow u_shadow; uniform samplerCube u_sky; uniform sampler2D u_ao;
            uniform vec2 u_size; uniform float u_showCascades;
            #ifdef SLOTS
            uniform vec4 u_slots[36]; uniform int u_slotCount;
            #else
            uniform sampler2D u_lamps; uniform int u_lampCount;
            uniform highp usampler2D u_blocks; uniform highp usampler2D u_lists; uniform vec2 u_slice;
            #endif

            struct Surf { vec3 p, n, v, diffuse, f0; float a2, k, nv; };

            vec3 brdf(Surf s, vec3 l) {
                float nl = dot(s.n, l);
                if (nl <= 0.0) return vec3(0.0);
                vec3 h = normalize(l + s.v);
                float nh = max(dot(s.n, h), 0.0), vh = max(dot(s.v, h), 0.0);
                float d = nh * nh * (s.a2 - 1.0) + 1.0;
                float D = s.a2 / (3.14159 * d * d);
                float V = 0.25 / ((nl * (1.0 - s.k) + s.k) * (s.nv * (1.0 - s.k) + s.k));
                vec3 F = s.f0 + (1.0 - s.f0) * pow(1.0 - vh, 5.0);
                return (s.diffuse * (1.0 - F) / 3.14159 + D * V * F) * nl;
            }

            vec3 lamp(vec4 place, vec4 color, vec4 dir, Surf s) {
                vec3 d = place.xyz - s.p;
                float d2 = dot(d, d), q = d2 / (place.w * place.w);
                if (q >= 1.0) return vec3(0.0);
                vec3 l = d * inversesqrt(d2);
                float w = (1.0 - q * q); w = w * w / (d2 + 0.05);
                if (color.w > -1.0) w *= smoothstep(color.w, dir.w, dot(-l, dir.xyz));
                return w > 0.0 ? color.rgb * w * brdf(s, l) : vec3(0.0);
            }

            float tap(int c, vec3 p, vec3 n) {
                vec4 q = u_cascades[c] * vec4(p + n * u_texels[c] * 1.5, 1.0);
                vec3 uv = q.xyz * 0.5 + 0.5;
                float sum = 0.0, t = 1.0 / 2048.0;
                for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++)
                    sum += texture(u_shadow, vec4(uv.xy + vec2(x, y) * t, float(c), uv.z - 0.0004));
                return sum / 9.0;
            }

            float sunShadow(vec3 p, vec3 n, float z, out int c) {
                c = z < u_splits.x ? 0 : z < u_splits.y ? 1 : z < u_splits.z ? 2 : 3;
                if (z > u_splits.w) return 1.0;
                float s = tap(c, p, n), end = u_splits[c], from = end * 0.9;
                if (z > from) s = mix(s, c < 3 ? tap(c + 1, p, n) : 1.0, (z - from) / (end - from));
                return s;
            }

            vec3 lit(vec3 p, vec3 albedo, vec3 n, vec3 orm, float ao) {
                Surf s;
                s.p = p; s.n = n; s.v = normalize(u_eye - p);
                s.f0 = mix(vec3(0.04), albedo, orm.b); s.diffuse = albedo * (1.0 - orm.b);
                float a = orm.g * orm.g; s.a2 = a * a; s.k = a * 0.5; s.nv = max(dot(n, s.v), 1e-3);
                float z = dot(p - u_eye, u_forward);
                int cascade = 0;
                vec3 sum = vec3(0.0);
                if (dot(n, u_sunDir) > 0.0) sum += u_sunColor * brdf(s, u_sunDir) * sunShadow(p, n, z, cascade);
                else if (u_showCascades > 0.5) sunShadow(p, n, z, cascade);
            #ifdef SLOTS
                for (int i = 0; i < u_slotCount; i++)
                    sum += lamp(u_slots[i * 3], u_slots[i * 3 + 1], u_slots[i * 3 + 2], s);
            #else
            #ifdef ALL
                for (int i = 0; i < u_lampCount; i++) {
            #else
                ivec2 tile = ivec2(gl_FragCoord.xy / u_size * vec2(16.0, 9.0));
                int slice = clamp(int(log(z) * u_slice.x + u_slice.y), 0, 23);
                uvec2 block = texelFetch(u_blocks, ivec2(tile.y * 16 + tile.x, slice), 0).rg;
                for (uint k = 0u; k < block.y; k++) {
                    uint at = block.x + k;
                    int i = int(texelFetch(u_lists, ivec2(int(at & 1023u), int(at >> 10u)), 0).r);
            #endif
                    sum += lamp(texelFetch(u_lamps, ivec2(0, i), 0), texelFetch(u_lamps, ivec2(1, i), 0),
                            texelFetch(u_lamps, ivec2(2, i), 0), s);
                }
            #endif
                vec4 r = orm.g * vec4(-1.0, -0.0275, -0.572, 0.022) + vec4(1.0, 0.0425, 1.04, -0.04);
                float a004 = min(r.x * r.x, exp2(-9.28 * s.nv)) * r.x + r.y;
                vec2 ab = vec2(-1.04, 1.04) * a004 + r.zw;
                float dark = min(ao, orm.r);
                sum += dark * (s.diffuse * textureLod(u_sky, n, 6.0).rgb
                        + (s.f0 * ab.x + ab.y) * textureLod(u_sky, reflect(-s.v, n), orm.g * 6.0).rgb);
                if (u_showCascades > 0.5) sum *= cascade == 0 ? vec3(1.6, 0.6, 0.6) : cascade == 1 ? vec3(0.6, 1.6, 0.6)
                        : cascade == 2 ? vec3(0.6, 0.6, 1.6) : vec3(1.4, 1.4, 0.5);
                return sum;
            }
            // bright samples must not win against dark ones when MSAA is averaged
            vec3 pack(vec3 c) {
            #ifdef PACKED
                return c / (1.0 + max(c.r, max(c.g, c.b)));
            #else
                return c;
            #endif
            }
            """;

    static final String FORWARD = MATERIAL + LIGHT + """
            layout(location = 0) out vec4 o;
            void main() {
                vec3 albedo, n, orm;
                material(albedo, n, orm);
                float ao = u_tint.a < 1.0 ? 1.0 : texture(u_ao, gl_FragCoord.xy / u_size).r;
                o = vec4(pack(lit(v_pos, albedo, n, orm, ao)), u_tint.a);
            }
            """;

    static final String GBUFFER = MATERIAL + """
            layout(location = 0) out vec4 o0; layout(location = 1) out vec4 o1; layout(location = 2) out vec4 o2;
            void main() {
                vec3 albedo, n, orm;
                material(albedo, n, orm);
                o0 = vec4(sqrt(albedo), orm.b); o1 = vec4(n, orm.g);
                o2 = vec4(normalize(v_normal) * 0.5 + 0.5, orm.r);
            }
            """;

    static final String SCREEN = """
            out vec2 v_uv;
            void main() {
                vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
                v_uv = p * 0.5 + 0.5; gl_Position = vec4(p, 1.0, 1.0);
            }
            """;

    static final String DEFERRED = """
            in vec2 v_uv;
            uniform sampler2D u_g0; uniform sampler2D u_g1; uniform sampler2D u_g2; uniform sampler2D u_depth;
            uniform mat4 u_inverse;
            """ + LIGHT + """
            layout(location = 0) out vec4 o;
            void main() {
                float d = texture(u_depth, v_uv).r;
                if (d >= 1.0) discard;
                vec4 p = u_inverse * vec4(vec3(v_uv, d) * 2.0 - 1.0, 1.0);
                vec4 g0 = texture(u_g0, v_uv), g1 = texture(u_g1, v_uv);
                o = vec4(lit(p.xyz / p.w, g0.rgb * g0.rgb, normalize(g1.xyz), vec3(texture(u_g2, v_uv).a, g1.a, g0.a),
                        texture(u_ao, v_uv).r), 1.0);
            }
            """;

    static final String SKY_COLOR = """
            uniform vec3 u_sunDir;
            vec3 skyColor(vec3 d) {
                vec3 c = d.y > 0.0 ? mix(vec3(1.0, 0.62, 0.38), vec3(0.16, 0.28, 0.55), pow(d.y, 0.45))
                        : mix(vec3(0.6, 0.42, 0.3), vec3(0.12, 0.1, 0.09), min(1.0, -d.y * 4.0));
                return c * 0.7 + vec3(3.0, 1.8, 0.9) * pow(max(dot(d, u_sunDir), 0.0), 60.0);
            }
            """;

    static final String SKY_FACE = "in vec2 v_uv; uniform vec3 u_x; uniform vec3 u_y; uniform vec3 u_z;\n" +
            SKY_COLOR + """
            layout(location = 0) out vec4 o;
            void main() {
                vec2 p = v_uv * 2.0 - 1.0;
                o = vec4(skyColor(normalize(u_x * p.x + u_y * p.y + u_z)), 1.0);
            }
            """;

    static final String SKY = "in vec2 v_uv; uniform mat4 u_inverse; uniform vec3 u_eye;\n" + SKY_COLOR + """
            layout(location = 0) out vec4 o;
            void main() {
                vec4 p = u_inverse * vec4(v_uv * 2.0 - 1.0, 1.0, 1.0);
                vec3 c = skyColor(normalize(p.xyz / p.w - u_eye));
            #ifdef PACKED
                c /= 1.0 + max(c.r, max(c.g, c.b));
            #endif
                o = vec4(c, 1.0);
            }
            """;

    /** Horizon search in three directions, at half size. */
    static final String AO = """
            in vec2 v_uv;
            uniform sampler2D u_depth; uniform sampler2D u_normals; uniform mat4 u_inverse; uniform mat4 u_view;
            uniform vec2 u_size; uniform float u_scale;
            layout(location = 0) out vec4 o;
            vec3 at(vec2 uv) {
                vec4 p = u_inverse * vec4(vec3(uv, textureLod(u_depth, uv, 0.0).r) * 2.0 - 1.0, 1.0);
                return p.xyz / p.w;
            }
            void main() {
                float d = textureLod(u_depth, v_uv, 0.0).r;
                if (d >= 1.0) { o = vec4(1.0); return; }
                vec3 p = at(v_uv);
                vec3 n = normalize(mat3(u_view) * (textureLod(u_normals, v_uv, 0.0).xyz * 2.0 - 1.0));
                ivec2 c = ivec2(gl_FragCoord.xy) & 3;
                float turn = float((c.x * 5 + c.y * 3) & 15) / 16.0, first = float((c.x * 3 + c.y * 7) & 15) / 16.0;
                float reach = min(0.6 * u_scale / -p.z, 0.15), hidden = 0.0;
                for (int i = 0; i < 3; i++) {
                    float a = (float(i) + turn) * 2.0944;
                    vec2 step = vec2(cos(a), sin(a) * u_size.x / u_size.y) * reach / 4.0;
                    float most = 0.0;
                    for (int k = 0; k < 4; k++) {
                        vec3 q = at(v_uv + step * (float(k) + 0.3 + first * 0.7)) - p;
                        float l = length(q);
                        most = max(most, (dot(q, n) / max(l, 1e-3) - 0.08) * clamp(1.0 - l / 0.6, 0.0, 1.0));
                    }
                    hidden += most;
                }
                o = vec4(clamp(1.0 - hidden * 0.65, 0.0, 1.0));
            }
            """;

    static final String AO_BLUR = """
            in vec2 v_uv;
            uniform sampler2D u_source; uniform sampler2D u_depth; uniform vec2 u_step; uniform vec2 u_planes;
            layout(location = 0) out vec4 o;
            float z(vec2 uv) { return u_planes.x / (u_planes.y - textureLod(u_depth, uv, 0.0).r); }
            void main() {
                float here = z(v_uv), sum = 0.0, all = 0.0;
                for (int i = -2; i <= 2; i++) {
                    vec2 uv = v_uv + u_step * float(i);
                    float w = max(0.0, 1.0 - abs(z(uv) - here) / (here * 0.03)) + 1e-4;
                    sum += texture(u_source, uv).r * w; all += w;
                }
                o = vec4(sum / all);
            }
            """;

    static final String RESOLVED = """
            in vec2 v_uv; uniform sampler2D u_source; layout(location = 0) out vec4 o;
            void main() { vec3 c = texture(u_source, v_uv).rgb; o = vec4(c / max(1.0 - max(c.r, max(c.g, c.b)),
                    1e-3), 1.0); }
            """;

    static final String DOWN = """
            in vec2 v_uv; uniform sampler2D u_source; uniform vec2 u_step; uniform float u_first;
            layout(location = 0) out vec4 o;
            void main() {
                vec3 c = vec3(0.0);
                for (int i = 0; i < 4; i++)
                    c += texture(u_source, v_uv + u_step * (vec2(i & 1, i >> 1) * 2.0 - 1.0)).rgb * 0.25;
                if (u_first > 0.5) { float m = max(c.r, max(c.g, c.b)); c *= max(m - 1.5, 0.0) / max(m, 1e-3); }
                o = vec4(c, 1.0);
            }
            """;

    static final String UP = """
            in vec2 v_uv; uniform sampler2D u_source; uniform vec2 u_step; layout(location = 0) out vec4 o;
            void main() {
                vec3 c = texture(u_source, v_uv).rgb * 0.25;
                for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) if (x != 0 || y != 0)
                    c += texture(u_source, v_uv + u_step * vec2(x, y)).rgb * (x * y == 0 ? 0.125 : 0.0625);
                o = vec4(c, 0.6);
            }
            """;

    static final String FINAL = """
            in vec2 v_uv; uniform sampler2D u_source; uniform sampler2D u_bloom; uniform sampler2D u_ao; uniform
                    float u_showAo;
            layout(location = 0) out vec4 o;
            vec3 neutral(vec3 c) {
                float x = min(c.r, min(c.g, c.b)), off = x < 0.08 ? x - 6.25 * x * x : 0.04;
                c -= off;
                float peak = max(c.r, max(c.g, c.b));
                if (peak < 0.76) return c;
                float d = 0.24, to = 1.0 - d * d / (peak + d - 0.76);
                c *= to / peak;
                return mix(c, vec3(to), 1.0 - 1.0 / (0.15 * (peak - to) + 1.0));
            }
            void main() {
                vec3 c = neutral(texture(u_source, v_uv).rgb + texture(u_bloom, v_uv).rgb * 0.12);
                if (u_showAo > 0.5) c = texture(u_ao, v_uv).rrr;
                o = vec4(pow(c, vec3(1.0 / 2.2)), 1.0);
            }
            """;

    private Glsl() {
    }
}
