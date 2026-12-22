// Made from graph-flag.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#if defined(texCoord0Flag) && !defined(textureFlag)
#define textureFlag
#endif
vec3 graph_normalValue;
#define EMBER_NORMAL(x) graph_normalValue
#include "ember/toon.glsl"
#include "ember/see_through.glsl"
#include "ember/uv.glsl"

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

vec2 graph_uv()
{
#ifdef textureFlag
	return v_texCoord0;
#else
	return ember_projectedUV(v_position, graph_normal());
#endif
}

void main()
{
	float window = seeThroughAlpha();
	float v1 = mod(floor(graph_uv().x * vec2(1.0, 3.0).x) + floor(graph_uv().y * vec2(1.0, 3.0).y), 2.0);
	vec3 v2 = mix(u_color.rgb, u_stripe.rgb, v1);
	vec4 baseColor = getBaseColor();
	baseColor.rgb = v2;
	vec3 v3 = normalize(cross(dFdx(v_position), dFdy(v_position)));
	graph_normalValue = normalize(v3);
	baseColor.a *= window;
	vec3 color = ember_pbrColor(baseColor);
#ifndef unlitFlag
	color += ember_rim(EMBER_NORMAL(getNormal()), normalize(u_cameraPosition.xyz - v_position), u_rimColor.rgb, u_rimWidth, u_rimStrength);
#endif
	ember_writeColor(color, baseColor);
}
