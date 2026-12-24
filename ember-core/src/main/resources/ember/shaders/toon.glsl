// Ember3D shader chunk "ember/toon.glsl" (F3-011, ADR3-010): cartoon shading on top of ember/pbr.glsl, fragment
// stage. Banded diffuse light, a hard highlight, a stepped shadow and a rim light. The hooks below use the parameters
// of the ember.toon shader (bands, bandSoftness, highlightThreshold, highlightStrength, shadowBrightness); a shader
// that defines the hooks itself before including this chunk needs none of them.

// x (0-1) stepped into `bands` levels from 1/bands to 1, with edges softened over `softness` of a band.
float ember_toonBands(float x, float bands, float softness)
{
	float t = x * bands;
	float level = min(floor(t) + smoothstep(1.0 - softness, 1.0, fract(t)), bands - 1.0);
	return (level + 1.0) / bands;
}

// 0 below the threshold, 1 above, with a narrow soft edge.
float ember_toonStep(float x, float threshold)
{
	return smoothstep(threshold * 0.9, threshold * 1.1, x);
}

// A rim light: colour * strength where the surface turns away from the viewer (n, v: normal and view direction).
vec3 ember_rim(vec3 n, vec3 v, vec3 color, float width, float strength)
{
	float r = 1.0 - clamp(dot(n, v), 0.0, 1.0);
	return color * (strength * smoothstep(1.0 - width, 1.0 - width + 0.05, r));
}

#ifndef EMBER_DIFFUSE_TERM
#define EMBER_DRAWN_LIGHT   // a drawing: the environment's ambient colours, no reflections (ember/surroundings.glsl)
#define EMBER_DIFFUSE_TERM(NdotL) ember_toonBands((NdotL), u_bands, u_bandSoftness)
#endif
#ifndef EMBER_SPECULAR_TERM
#define EMBER_SPECULAR_TERM(x) (u_highlightStrength * ember_toonStep((x), u_highlightThreshold))
#endif
#ifndef EMBER_SHADOW_TERM
#define EMBER_SHADOW_STEPPED   // the edge is cut at one half: no pattern in it (ember/shadows.glsl)
#define EMBER_SHADOW_TERM(s) mix(u_shadowBrightness, 1.0, step(0.5, (s)))
#endif

#include "ember/pbr.glsl"
