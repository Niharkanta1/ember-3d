// Demo water (F3-011): a game's own shader, written against the engine's chunks. Cartoon water: two-tone colour
// from the wave height, hard foam on the crests, two-step lighting and a bright rim at grazing angles.
#define EMBER_DIFFUSE_TERM(NdotL) (0.65 + 0.35 * step(0.4, (NdotL)))
#include "ember/lights.glsl"
#include "ember/output.glsl"
#include "glsl.waves.glsl"

void main()
{
	vec2 p = v_position.xz * u_waveScale;
	float e = 0.05;
	float h = waves(p);
	vec3 n = normalize(vec3(h - waves(p + vec2(e, 0.0)), e * 3.0, h - waves(p + vec2(0.0, e))));
	vec3 colour = mix(u_deep.rgb, u_shallow.rgb, smoothstep(-0.15, 0.25, h));
	colour = mix(colour, u_foam.rgb, smoothstep(u_foamLevel, u_foamLevel + 0.03, h));
	vec3 v = normalize(u_cameraPosition.xyz - v_position);
	float rim = step(0.75, 1.0 - max(dot(n, v), 0.0));
	vec3 lit = colour * ember_diffuseLight(n) + u_shallow.rgb * (0.35 * rim);
	ember_writeColor(lit, vec4(colour, u_alpha));
}
