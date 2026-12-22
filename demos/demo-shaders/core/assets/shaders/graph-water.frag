// Made from graph-water.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
float graph_roughnessValue;
#define EMBER_ROUGHNESS(x) graph_roughnessValue
float graph_metalValue;
#define EMBER_METAL(x) graph_metalValue
vec3 graph_normalValue;
#define EMBER_NORMAL(x) graph_normalValue
#include "ember/pbr.glsl"
#include "ember/see_through.glsl"
#include "ember/scene_depth.glsl"
#include "ember/noise.glsl"

float graph_divide(float a, float b)
{
	return a * b / max(b * b, float(1.0e-12));
}

float graph_simplex(vec2 p)
{
	vec2 i = floor(p + (p.x + p.y) * 0.36602540);
	vec2 a = p - i + (i.x + i.y) * 0.21132487;
	vec2 o = a.x > a.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
	vec2 b = a - o + 0.21132487;
	vec2 c = a - 0.57735027;
	vec3 h = max(0.5 - vec3(dot(a, a), dot(b, b), dot(c, c)), 0.0);
	vec3 t = 6.2831853 * vec3(ember_hash(i), ember_hash(i + o), ember_hash(i + 1.0));
	vec3 g = vec3(dot(a, vec2(cos(t.x), sin(t.x))), dot(b, vec2(cos(t.y), sin(t.y))), dot(c, vec2(cos(t.z), sin(t.z))));
	return clamp(0.5 + 65.0 * dot(h * h * h * h, g), 0.0, 1.0);
}

vec3 graph_normal()
{
#ifdef normalFlag
#ifdef tangentFlag
	return normalize(v_TBN[2]);
#else
	return normalize(v_normal);
#endif
#else
	return vec3(0.0, 1.0, 0.0);
#endif
}

vec3 graph_heightNormal(float h, vec3 n, vec3 p)
{
	vec3 dx = dFdx(p);
	vec3 dy = dFdy(p);
	vec3 a = cross(dy, n);
	vec3 b = cross(n, dx);
	float d = dot(dx, a);
	vec3 g = sign(d) * (dFdx(h) * a + dFdy(h) * b);
	return normalize(max(abs(d), 1.0e-12) * n - g);
}

void main()
{
	float window = seeThroughAlpha();
	float v1 = ember_thickness();
	float v2 = graph_divide(v1, u_clearDepth);
	float v3 = clamp(v2, 0.0, 1.0);
	vec3 v4 = mix(u_shallow.rgb, u_deep.rgb, v3);
	float v5 = smoothstep(0.05, 0.35, v1);
	float v6 = float(1.0) - v5;
	vec3 v7 = mix(v4, vec3(0.93, 0.98, 1.0), v6);
	float v8 = float(vec2(0.55, 0.95).x) + (v3 - float(vec2(0.0, 1.0).x)) * ((vec2(0.55, 0.95).y - vec2(0.55, 0.95).x) / (vec2(0.0, 1.0).y - vec2(0.0, 1.0).x));
	vec4 baseColor = vec4(v7, v8);
	graph_roughnessValue = 0.12;
	graph_metalValue = 0.0;
	vec2 v9 = vec2(v_position.x, v_position.z);
	vec2 v10 = v9 * vec2(0.9, 0.9) + vec2(0.0, 0.0) + vec2(0.12, 0.07) * u_time;
	float v11 = graph_simplex(v10 * 1.0);
	vec2 v12 = v9 * vec2(1.7, 1.7) + vec2(0.0, 0.0) + vec2(-0.1, 0.16) * u_time;
	float v13 = graph_simplex(v12 * 1.0);
	float v14 = v11 + v13;
	vec3 v15 = graph_heightNormal(v14 * 0.25, graph_normal(), v_position);
	graph_normalValue = normalize(v15);
	baseColor.a *= window;
	vec3 color = ember_pbrColor(baseColor);
	ember_writeColor(color, baseColor);
}
