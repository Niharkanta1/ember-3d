// Made from graph-rock.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
float graph_roughnessValue;
#define EMBER_ROUGHNESS(x) graph_roughnessValue
float graph_metalValue;
#define EMBER_METAL(x) graph_metalValue
vec3 graph_normalValue;
#define EMBER_NORMAL(x) graph_normalValue
#include "ember/pbr.glsl"
#include "ember/see_through.glsl"
#include "ember/noise.glsl"
varying vec3 v_localPosition;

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

vec4 graph_sample(sampler2D t, vec2 uv)
{
	return textureGrad(t, fract(uv), dFdx(uv), dFdy(uv));
}

vec3 graph_triplanar(sampler2D t, vec3 p, vec3 n, float sharpness)
{
	vec3 w = pow(abs(n), vec3(sharpness));
	w /= w.x + w.y + w.z;
	return graph_sample(t, p.zy).rgb * w.x + graph_sample(t, p.xz).rgb * w.y + graph_sample(t, p.xy).rgb * w.z;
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
	vec3 v1 = SRGBtoLINEAR(vec4(graph_triplanar(u_rockPicture, v_position / max(1.2, 0.001), graph_normal(), 4.0), 1.0)).rgb;
	vec3 v2 = v1 * u_rockColor.rgb;
	float v3 = ember_valueNoise3(v_localPosition * 3.0);
	float v4 = v3 * 0.35;
	float v5 = graph_normal().y + v4;
	float v6 = smoothstep(0.45, 0.75, v5);
	vec3 v7 = mix(v2, u_mossColor.rgb, v6);
	vec4 baseColor = getBaseColor();
	baseColor.rgb = v7;
	graph_roughnessValue = 0.9;
	graph_metalValue = 0.0;
	float v8 = dot(v1, vec3(0.2126, 0.7152, 0.0722));
	vec3 v9 = graph_heightNormal(v8 * 0.03, graph_normal(), v_position);
	graph_normalValue = normalize(v9);
	baseColor.a *= window;
	vec3 color = ember_pbrColor(baseColor);
	ember_writeColor(color, baseColor);
}
