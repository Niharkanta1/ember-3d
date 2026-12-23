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

            uniform float u_wet; uniform float u_boxed;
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

            // where a ray from p meets the box round the probe, seen from the probe's middle
            vec3 seen(vec3 p, vec3 d) {
                if (u_boxed < 0.5) return d;
                vec3 low = vec3(-14.0, -0.5, -34.0), high = vec3(14.0, 14.0, 24.0), i = 1.0 / d;
                vec3 t = max((low - p) * i, (high - p) * i);
                return p + d * min(t.x, min(t.y, t.z)) - vec3(0.0, 2.2, 0.0);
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
                        + (s.f0 * ab.x + ab.y) * textureLod(u_sky, seen(p, reflect(-s.v, n)), orm.g * 6.0).rgb);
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
            float dice(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
            float soft(vec2 p) {
                vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
                return mix(mix(dice(i), dice(i + vec2(1, 0)), f.x), mix(dice(i + vec2(0, 1)), dice(i + vec2(1, 1)),
                        f.x),
                        f.y);
            }
            layout(location = 0) out vec4 o;
            void main() {
                vec3 albedo, n, orm;
                if (u_tint.a > 1.5) { o = vec4(pack(u_tint.rgb * u_tint.a), 1.0); return; }
                material(albedo, n, orm);
                if (u_wet > 0.0) {                      // water lies where the stone is flat and low
                    float low = soft(v_pos.xz * 0.45) + 0.4 * soft(v_pos.xz * 1.3) + 0.12 * soft(v_pos.xz * 5.0);
                    float w = u_wet * smoothstep(0.75, 0.97, normalize(v_normal).y);
                    float pool = w * smoothstep(0.86, 0.62, low);
                    albedo *= 1.0 - 0.45 * w; orm.g = mix(orm.g * (1.0 - 0.25 * w), 0.06, pool * pool);
                    n = normalize(mix(n, normalize(v_normal), min(1.0, pool * 4.0) * 0.98)); orm.r = mix(orm.r, 1.0,
                            pool);
                }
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
            #ifdef NIGHT
            float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
            float noise(vec2 p) {
                vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)),
                        f.x), f.y);
            }
            vec3 skyColor(vec3 d) {
                float up = max(d.y, 0.0), m = max(dot(d, u_sunDir), 0.0);
                vec3 c = mix(vec3(0.05, 0.085, 0.12), vec3(0.004, 0.009, 0.024), pow(up, 0.45));
                vec2 q = d.xz / (up + 0.25) * 2.2;
                float cloud = noise(q) * 0.5 + noise(q * 2.1) * 0.27 + noise(q * 4.3) * 0.14 + noise(q * 9.1) * 0.07;
                cloud = smoothstep(0.42, 0.8, cloud) * smoothstep(0.0, 0.2, d.y);
                c += vec3(0.1, 0.15, 0.22) * (pow(m, 12.0) + 0.12) * (0.4 + cloud) + vec3(0.2, 0.28, 0.36) * pow(m,
                        220.0);
                c += vec3(3.4, 3.9, 4.4) * smoothstep(0.99905, 0.9993, m)
                        * (0.65 + 0.5 * noise(d.xy * 70.0)) * (1.0 - 0.5 * cloud);
            #ifdef STARS
                vec2 s = vec2(atan(d.z, d.x) * 90.0, d.y * 110.0);
                float star = hash(floor(s));
                c += vec3(0.8, 0.9, 1.0) * step(0.988, star) * smoothstep(0.3, 0.0, length(fract(s) - 0.5))
                        * (1.0 - cloud) * smoothstep(0.05, 0.4, d.y) * star;
            #endif
                return c;
            }
            #else
            vec3 skyColor(vec3 d) {
                vec3 c = d.y > 0.0 ? mix(vec3(1.0, 0.62, 0.38), vec3(0.16, 0.28, 0.55), pow(d.y, 0.45))
                        : mix(vec3(0.6, 0.42, 0.3), vec3(0.12, 0.1, 0.09), min(1.0, -d.y * 4.0));
                return c * 0.7 + vec3(3.0, 1.8, 0.9) * pow(max(dot(d, u_sunDir), 0.0), 60.0);
            }
            #endif
            """;

    /** Fog that is lit: along each ray, how much moon and lamps shine into it. Half size. */
    static final String FOG = """
            in vec2 v_uv; uniform sampler2D u_depth; uniform mat4 u_inverse; uniform float u_time;
            """ + LIGHT + """
            layout(location = 0) out vec4 o;
            float hash(vec3 p) { return fract(sin(dot(p, vec3(12.9898, 78.233, 37.719))) * 43758.5453); }
            float noise(vec3 p) {
                vec3 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
                return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i +
                        vec3(1, 1, 0)), f.x), f.y),
                        mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)),
                                hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
            }
            void main() {
                vec4 q = u_inverse * vec4(vec3(v_uv, textureLod(u_depth, v_uv, 0.0).r) * 2.0 - 1.0, 1.0);
                vec3 ray = q.xyz / q.w - u_eye;
                float all = length(ray); ray /= all;
                float end = min(all, 55.0), clear = 1.0;
                ivec2 c = ivec2(gl_FragCoord.xy) & 3;
                float first = (float((c.x * 5 + c.y * 3 + (c.x & c.y) * 7) & 15) + 0.5) / 16.0;
                float g = 0.72, m = dot(ray, u_sunDir);
                float moon = (1.0 - g * g) / (12.566 * pow(1.0 + g * g - 2.0 * g * m, 1.5)) * 0.3 + 0.012;
                vec3 sum = vec3(0.0);
                ivec2 tile = ivec2(v_uv * vec2(16.0, 9.0));
                float before = 0.0;
                for (int i = 0; i < 40; i++) {
                    float f = (float(i) + first) / 40.0, t = end * f * f;      // closer together near the eye
                    float len = end * (2.0 * f) / 40.0;
                    vec3 p = u_eye + ray * t;
                    float d = 0.055 * exp(-max(p.y, 0.0) * 0.35)
                            * (0.35 + 1.5 * noise(p * vec3(0.35, 0.7, 0.35) + vec3(u_time * 0.1, 0.0, u_time * 0.05)));
                    float z = max(dot(p - u_eye, u_forward), 0.1);
                    int k = z < u_splits.x ? 0 : z < u_splits.y ? 1 : z < u_splits.z ? 2 : 3;
                    vec3 uv = (u_cascades[k] * vec4(p, 1.0)).xyz * 0.5 + 0.5;
                    vec3 light = u_sunColor * moon * texture(u_shadow, vec4(uv.xy, float(k), uv.z - 0.0004));
                    light += vec3(0.004, 0.007, 0.010);
                    int slice = clamp(int(log(z) * u_slice.x + u_slice.y), 0, 23);
                    uvec2 block = texelFetch(u_blocks, ivec2(tile.y * 16 + tile.x, slice), 0).rg;
                    for (uint n = 0u; n < block.y; n++) {
                        uint at = block.x + n;
                        int l = int(texelFetch(u_lists, ivec2(int(at & 1023u), int(at >> 10u)), 0).r);
                        vec4 place = texelFetch(u_lamps, ivec2(0, l), 0);
                        vec3 way = place.xyz - p;
                        float d2 = dot(way, way), e = max(1.0 - d2 * d2 / pow(place.w, 4.0), 0.0);
                        light += texelFetch(u_lamps, ivec2(1, l), 0).rgb * e * e / (d2 + 0.15) * 0.0796;
                    }
                    float kept = exp(-d * len);
                    sum += clear * (1.0 - kept) * light; clear *= kept;
                }
                o = vec4(sum, clear);
            }
            """;

    static final String FOG_BLUR = """
            in vec2 v_uv;
            uniform sampler2D u_source; uniform sampler2D u_depth; uniform vec2 u_step; uniform vec2 u_planes;
            layout(location = 0) out vec4 o;
            float z(vec2 uv) { return u_planes.x / (u_planes.y - textureLod(u_depth, uv, 0.0).r); }
            void main() {
                float here = z(v_uv), all = 0.0; vec4 sum = vec4(0.0);
                for (int i = -3; i <= 3; i++) {
                    vec2 uv = v_uv + u_step * float(i);
                    float w = max(0.0, 1.0 - abs(z(uv) - here) / (here * 0.1)) * (4.0 - abs(float(i))) + 1e-4;
                    sum += texture(u_source, uv) * w; all += w;
                }
                o = sum / all;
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
                    float u_showAo; uniform float u_film;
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
                vec3 c = texture(u_source, v_uv).rgb + texture(u_bloom, v_uv).rgb * 0.12;
                if (u_film > 0.5) {
                    c *= 1.25;                                                      // exposure
                    c = clamp(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0);   // filmic curve
                    float l = dot(c, vec3(0.3, 0.6, 0.1));
                    c *= mix(vec3(0.86, 1.0, 1.14), vec3(1.06, 1.0, 0.92), smoothstep(0.05, 0.5, l));   // grading
                    vec2 e = v_uv - 0.5;
                    c *= 1.0 - 0.9 * dot(e, e);
                } else c = neutral(c);
                if (u_showAo > 0.5) c = texture(u_ao, v_uv).rrr;
                o = vec4(pow(c, vec3(1.0 / 2.2)), 1.0);
            }
            """;

    private Glsl() {
    }
}
