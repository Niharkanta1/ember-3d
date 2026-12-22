// Made from graph-heat-haze.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#include "ember/post.glsl"
#include "ember/noise.glsl"
varying vec2 v_uv;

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

vec3 graph_scene(vec2 uv)
{
	return texture(u_source, uv).rgb;
}

void main()
{
	vec2 v1 = v_uv * vec2(14.0, 9.0) + vec2(0.0, 0.0) + vec2(0.1, -1.1) * u_time;
	float v2 = graph_simplex(v1 * 1.0);
	float v3 = v2 - 0.5;
	vec2 v4 = v_uv * vec2(11.0, 12.0) + vec2(7.0, 3.0) + vec2(-0.2, -1.4) * u_time;
	float v5 = graph_simplex(v4 * 1.0);
	float v6 = v5 - 0.5;
	vec2 v7 = vec2(v3, v6);
	vec2 v8 = v7 * vec2(u_strength);
	float v9 = ember_sceneDistance(v_uv);
	float v10 = smoothstep(4.0, 16.0, v9);
	vec2 v11 = v8 * vec2(v10);
	vec2 v12 = v_uv + v11;
	vec3 v13 = graph_scene(v12);
	out_FragColor = vec4(v13, 1.0);
}
