// Ember3D shader chunk "ember/surroundings_filter.frag" (F3-154): one side of one level of a cube of surroundings.
// EMBER_FILTER: 0 takes it from a picture, 1 blurs for a roughness, 2 gathers the light on a matt surface.

varying vec3 v_direction;
const float PI = 3.14159265;

#if EMBER_FILTER == 0
uniform sampler2D u_emberPicture;
uniform vec3 u_emberPart;       // the lower edge of this side in the picture, points of the cube, points of the picture
uniform float u_emberGamma;     // 2.2 for screen colours, 1 for light

void main()
{
	ivec2 to = ivec2(gl_FragCoord.xy);
	int each = int(u_emberPart.z / u_emberPart.y);   // how many points of the picture make one of the cube, across
	vec3 c = vec3(0.0);
	for (int y = 0; y < each; y++) {
		for (int x = 0; x < each; x++) {
			vec3 light = texelFetch(u_emberPicture, ivec2(to.x * each + x, to.y * each + y + int(u_emberPart.x)), 0).rgb;
			c += pow(max(light, vec3(0.0)), vec3(u_emberGamma));
		}
	}
	out_FragColor = vec4(min(c / float(each * each), vec3(60000.0)), 1.0);
}
#endif

#if EMBER_FILTER == 1
uniform samplerCube u_emberSource;
uniform float u_emberRoughness;
uniform float u_emberSize;      // points of the source's side
uniform int u_emberSamples;

float ember_mirrored(uint i)   // the bits of i behind the point (Van der Corput)
{
	i = (i << 16u) | (i >> 16u);
	i = ((i & 0x55555555u) << 1u) | ((i & 0xAAAAAAAAu) >> 1u);
	i = ((i & 0x33333333u) << 2u) | ((i & 0xCCCCCCCCu) >> 2u);
	i = ((i & 0x0F0F0F0Fu) << 4u) | ((i & 0xF0F0F0F0u) >> 4u);
	i = ((i & 0x00FF00FFu) << 8u) | ((i & 0xFF00FF00u) >> 8u);
	return float(i) * 2.3283064365386963e-10;
}

void main()
{
	vec3 n = normalize(v_direction);
	if (u_emberRoughness == 0.0) {
		out_FragColor = vec4(textureLod(u_emberSource, n, 0.0).rgb, 1.0);
		return;
	}
	vec3 side = normalize(cross(abs(n.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), n));
	vec3 other = cross(n, side);
	float a = u_emberRoughness * u_emberRoughness;
	float point = 4.0 * PI / (6.0 * u_emberSize * u_emberSize);
	vec3 sum = vec3(0.0);
	float weights = 0.0;
	for (int i = 0; i < u_emberSamples; i++) {
		// directions as often as facets of a rough surface (GGX) face them; each looks at as much as it stands for
		float v = (float(i) + 0.5) / float(u_emberSamples);
		float turn = 2.0 * PI * ember_mirrored(uint(i));
		float c2 = (1.0 - v) / (1.0 + (a * a - 1.0) * v);
		float c = sqrt(c2);
		float s = sqrt(1.0 - c2);
		vec3 h = side * (s * cos(turn)) + other * (s * sin(turn)) + n * c;
		vec3 l = 2.0 * c * h - n;
		float weight = dot(n, l);
		if (weight > 0.0) {
			float d = c2 * (a * a - 1.0) + 1.0;
			float often = a * a / (PI * d * d) * 0.25;
			float level = max(0.5 * log2(1.0 / (float(u_emberSamples) * often * point)) + 1.0, 0.0);
			sum += textureLod(u_emberSource, l, level).rgb * weight;
			weights += weight;
		}
	}
	out_FragColor = vec4(sum / weights, 1.0);
}
#endif

#if EMBER_FILTER == 2
uniform samplerCube u_emberSource;
const int SIDE = 16;             // the source's level that is that small
uniform float u_emberLevel;

void main()
{
	vec3 n = normalize(v_direction);
	vec3 sum = vec3(0.0);
	float weights = 0.0;
	for (int y = 0; y < SIDE; y++) {
		for (int x = 0; x < SIDE; x++) {
			vec2 p = (vec2(float(x), float(y)) + 0.5) * 2.0 / float(SIDE) - 1.0;
			float far = 1.0 + dot(p, p);
			float share = 1.0 / (far * sqrt(far));   // how large the point looks from the middle
			vec3 to[6] = vec3[6](vec3(1.0, p), vec3(-1.0, p), vec3(p.x, 1.0, p.y), vec3(p.x, -1.0, p.y), vec3(p, 1.0),
					vec3(p, -1.0));
			for (int i = 0; i < 6; i++) {
				float weight = max(dot(n, to[i]) / sqrt(far), 0.0) * share;
				if (weight > 0.0) {
					sum += textureLod(u_emberSource, to[i], u_emberLevel).rgb * weight;
					weights += weight;
				}
			}
		}
	}
	out_FragColor = vec4(sum / weights, 1.0);
}
#endif
