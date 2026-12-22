// Made from graph-hologram.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#include "ember/output.glsl"
#include "ember/see_through.glsl"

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

void main()
{
	float window = seeThroughAlpha();
	float v1 = pow(1.0 - clamp(abs(dot(graph_normal(), normalize(u_cameraPosition.xyz - v_position))), 0.0, 1.0), 2.0);
	float v2 = v_position.y * u_lines;
	float v3 = u_time * -0.7;
	float v4 = v2 + v3;
	float v5 = fract(v4);
	float v6 = smoothstep(0.3, 0.7, v5);
	float v7 = v6 * 0.35;
	float v8 = v1 + v7;
	float v9 = v8 + 0.45;
	vec3 v10 = u_color.rgb * vec3(v9);
	float v11 = clamp(v8, 0.0, 1.0);
	vec4 baseColor = vec4(v10, v11);
	baseColor.a *= window;
	vec3 color = baseColor.rgb;
	ember_writeColor(color, baseColor);
}
