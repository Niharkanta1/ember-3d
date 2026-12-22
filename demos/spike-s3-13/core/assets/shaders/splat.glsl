// Spike S3-13: ember.ground with 1, 2 or 4 textured layers.
#include "ember/lights.glsl"
#include "ember/output.glsl"

vec3 layers()
{
	vec2 at = v_position.xz;
	vec3 c = texture(u_layer0, at * 0.25).rgb;
#if LAYERS > 1
#ifdef VERTEX_WEIGHTS
	vec4 w = v_color;
#else
	vec4 w = texture(u_weights, at / 256.0);
	w.a = 1.0 - w.r - w.g - w.b;
#endif
	c = c * w.r + texture(u_layer1, at * 0.31).rgb * w.g;
#if LAYERS > 2
	c += texture(u_layer2, at * 0.17).rgb * w.b + texture(u_layer3, at * 0.23).rgb * w.a;
#endif
#endif
	return pow(c, vec3(2.2));
}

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
	vec4 baseColor = vec4(layers(), 1.0);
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
