// Ember3D built-in shader ember.toon, fragment stage (F3-011, ADR3-010): cartoon bands, a hard highlight, a stepped
// shadow and a rim light.
#include "ember/toon.glsl"
#include "ember/see_through.glsl"

void main()
{
	float window = seeThroughAlpha();
	vec4 baseColor = getBaseColor();
	baseColor.a *= window;
	vec3 color = ember_pbrColor(baseColor);
#ifndef unlitFlag
	vec3 n = getNormal();
	vec3 v = normalize(u_cameraPosition.xyz - v_position);
	color += ember_rim(n, v, u_rimColor.rgb, u_rimWidth, u_rimStrength);
#endif
	ember_writeColor(color, baseColor);
}
