// Ember3D built-in shader ember.rim, fragment stage (F3-016): PBR (toon = 0) or cartoon (toon = 1) lighting plus a
// fresnel rim, rimColor * rimStrength * (1 - n.v)^rimPower, for highlights, shields and "selected" looks.
#define EMBER_DIFFUSE_TERM(NdotL) mix((NdotL), ember_toonBands((NdotL), 3.0, 0.05), u_toon)
#define EMBER_SPECULAR_TERM(x) mix((x), ember_toonStep((x), 0.6), u_toon)
#define EMBER_SHADOW_TERM(s) mix((s), mix(0.35, 1.0, step(0.5, (s))), u_toon)
#include "ember/toon.glsl"

void main()
{
	vec4 baseColor = getBaseColor();
	vec3 color = ember_pbrColor(baseColor);
#ifndef unlitFlag
	vec3 v = normalize(u_cameraPosition.xyz - v_position);
	float fresnel = 1.0 - clamp(dot(getNormal(), v), 0.0, 1.0);
	float rim = pow(fresnel, max(u_rimPower, 0.01));
	rim = mix(rim, step(0.5, rim), u_toon);
	color += u_rimColor.rgb * (u_rimStrength * rim);
#endif
	ember_writeColor(color, baseColor);
}
