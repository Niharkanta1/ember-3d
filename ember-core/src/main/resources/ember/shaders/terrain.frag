// Ember3D built-in shader ember.terrain, fragment stage (F3-113): the look of ember.ground on the layers of a landscape.
// Toon bands, ambient light, the sun and one sample of its shadow map, and fog; no other light.
#include "ember/lights.glsl"
#include "ember/output.glsl"
#include "ember/terrain.glsl"

#ifdef shadowMapFlag
// 1 where the sun reaches the ground, shadowBrightness in a shadow.
float ember_groundShadow()
{
	float size = 0.5 / u_shadowPCFOffset;
	vec2 slope = ember_shadowSlope();
	float lit = ember_shadowSample(floor(v_shadowMapUv.xy * size), size, slope, ember_shadowBias(slope));
	return EMBER_SHADOW_FADE(mix(u_shadowBrightness, 1.0, lit));
}
#endif

void main()
{
	vec4 baseColor = vec4(ember_terrainColor(normalize(v_normal).y), 1.0);
#ifdef lightingFlag
	vec3 light = vec3(0.0);
#if numDirectionalLights > 0
	float t = clamp(dot(normalize(v_normal), normalize(-u_dirLights[0].direction)), 0.0, 1.0) * u_bands;
	float level = min(floor(t) + smoothstep(1.0 - u_bandSoftness, 1.0, fract(t)), u_bands - 1.0);
	// 0.96: what a matt surface of ember.toon leaves to its colour, the rest being its highlight
	light = u_dirLights[0].color * ((level + 1.0) / u_bands * 0.96 / M_PI);
#ifdef shadowMapFlag
	light *= ember_groundShadow();
#endif
#endif
#ifdef ambientLightFlag
	light += EMBER_AMBIENT(normalize(v_normal));
#endif
	ember_writeColor(baseColor.rgb * 0.96 * light, baseColor);
#else
	ember_writeColor(baseColor.rgb, baseColor);
#endif
}
