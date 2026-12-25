// Ember3D built-in shader ember.water, fragment stage (F3-016): stylised water for a horizontal surface. Two layers of
// value noise scrolling in different directions make waves that bend the light; the water's thickness over the scene
// behind it (feature sceneDepth) blends the shallow colour into the deep one and raises the opacity, and draws foam
// where the water meets geometry. Crests above crestFoam foam too. Lit by ambient and directional light only. Use it
// with blend alpha and no depth write.
#define EMBER_DIFFUSE_TERM(NdotL) mix((NdotL), 0.6 + 0.4 * step(0.35, (NdotL)), u_toon)
#include "ember/lights.glsl"
#include "ember/output.glsl"
#include "ember/noise.glsl"
#include "ember/scene_depth.glsl"

// The light on the water: ambient and the directional lights, without shadows, point or spot lights, which cost a
// lot over a surface that fills half the screen (measured on the phone) and show little on moving water.
vec3 ember_waterLight(vec3 n)
{
	vec3 light = vec3(0.0);
#if numDirectionalLights > 0
	for (int i = 0; i < numDirectionalLights; i++) {
#ifdef emberCloudShadowFlag
		if (i == 1) light *= ember_cloudShadow();   // which is the first one's so far
#endif
		light += u_dirLights[i].color * EMBER_DIFFUSE_TERM(clamp(dot(n, normalize(-u_dirLights[i].direction)), 0.0,
				1.0));
	}
#endif
	light /= M_PI;
#ifdef ambientLightFlag
	light += EMBER_AMBIENT(n);
#endif
	return light;
}

// Wave height at p (noise units), about 0-1.
float ember_waterHeight(vec2 p)
{
	float t = u_time * u_waveSpeed;
	float a = ember_valueNoise(p + vec2(t, t * 0.6));
	float b = ember_valueNoise(p * 1.9 + vec2(-t * 0.8, t * 0.5) + 13.0);
	return a * 0.65 + b * 0.35;
}

void main()
{
	vec2 p = v_position.xz * u_waveScale;
	float h = ember_waterHeight(p);
	// the wave slope from screen-space derivatives: one height per pixel instead of three (phones)
	vec2 px = dFdx(p);
	vec2 py = dFdy(p);
	float det = px.x * py.y - px.y * py.x;
	vec2 slope = abs(det) > 1e-8 ? vec2(dFdx(h) * py.y - dFdy(h) * px.y, dFdy(h) * px.x - dFdx(h) * py.x) / det
			: vec2(0.0);
	vec3 n = normalize(vec3(-slope.x * u_waveStrength * 0.25, 1.0, -slope.y * u_waveStrength * 0.25));

	float thickness = ember_thickness();
	float depth = clamp(thickness / max(u_depthFade, 0.001), 0.0, 1.0);
	vec3 color = mix(u_shallow.rgb, u_deep.rgb, depth);

	// foam where the water meets geometry, its edge broken up by the waves, and on high crests
	float shore = 1.0 - clamp(thickness / max(u_foamWidth, 0.001), 0.0, 1.0);
	float foam = step(0.35 + 0.4 * h, shore);
	foam = max(foam, step(u_crestFoam, h) * step(u_crestFoam, 0.999));
	color = mix(color, u_foam.rgb, foam);

	vec3 v = normalize(u_cameraPosition.xyz - v_position);
	float fresnel = 1.0 - clamp(dot(n, v), 0.0, 1.0);
	float rim = mix(pow(fresnel, 4.0), step(0.8, fresnel), u_toon);
	vec3 lit = color * ember_waterLight(n) + u_shallow.rgb * (0.35 * rim);

	float alpha = mix(u_clarity * 0.3, u_clarity, depth);
	alpha = max(max(alpha, foam), mix(alpha, 1.0, fresnel * fresnel * 0.6));
	ember_writeColor(lit, vec4(color, clamp(alpha, 0.0, 1.0)));
}
