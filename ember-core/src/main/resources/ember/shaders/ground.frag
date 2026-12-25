// Ember3D built-in shader ember.ground, fragment stage (F3-083): the look of ember.toon without a highlight and a rim,
// for ground that fills the screen on a phone. Toon bands from the vertex colour, ambient light, the sun and one
// sample of its shadow map, and fog. No textures; other directional, point and spot lights do not light it.
#include "ember/lights.glsl"
#include "ember/output.glsl"

#ifdef shadowMapFlag
// 1 where the sun reaches the ground, shadowBrightness in a shadow.
float ember_groundShadow()
{
	return EMBER_SHADOW_FADE(mix(u_shadowBrightness, 1.0, ember_shadowOne()));
}
#endif

void main()
{
#ifdef EMBER_GROUND_COLOR
	vec4 baseColor = ember_groundColor();   // from the file that includes this one
#else
	vec4 baseColor = getBaseColor();
#endif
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
#ifdef emberCloudShadowFlag
	light *= ember_cloudShadow();
#endif
#endif
#ifdef emberLampsFlag
	light += ember_lampLight(normalize(v_normal)) / M_PI;
#endif
#ifdef ambientLightFlag
	light += EMBER_AMBIENT(normalize(v_normal)) * ember_open();
#endif
	ember_writeColor(baseColor.rgb * 0.96 * light, baseColor);
#else
	ember_writeColor(baseColor.rgb, baseColor);
#endif
}
