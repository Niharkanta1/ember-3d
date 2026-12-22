// Made from graph-dissolve.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#include "ember/toon.glsl"
#include "ember/see_through.glsl"
#include "ember/noise.glsl"
varying vec3 v_localPosition;

void main()
{
	float window = seeThroughAlpha();
	float v1 = ember_valueNoise3(v_localPosition * u_patternScale);
	float v2 = clamp(u_amount, 0.0, 1.0);
	float v3 = step(v2, v1) * step(v2, 0.9999);
	vec4 baseColor = getBaseColor();
	baseColor.a = v3;
	if (baseColor.a < 0.5) {
		discard;
	}
	baseColor.a *= window;
	vec3 color = ember_pbrColor(baseColor);
#ifndef unlitFlag
	color += ember_rim(EMBER_NORMAL(getNormal()), normalize(u_cameraPosition.xyz - v_position), u_rimColor.rgb, u_rimWidth, u_rimStrength);
#endif
	float v4 = step(0.0001, v2) * (1.0 - step(v2 + 0.08, v1));
	vec3 v5 = u_edgeColor.rgb * vec3(3.0);
	vec3 v6 = vec3(v4) * v5;
	color += v6;
	ember_writeColor(color, baseColor);
}
