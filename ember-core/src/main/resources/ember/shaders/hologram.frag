// Ember3D built-in shader ember.hologram, fragment stage (F3-016): unlit. The colour is strongest at the silhouette
// (a fresnel rim), cut by horizontal scan lines that move up in world space, with a random flicker. alpha sets the
// opacity; use it with blend additive or alpha, no depth write, and cull none to see the back.
#include "ember/output.glsl"
#include "ember/noise.glsl"

void main()
{
	vec3 v = normalize(u_cameraPosition.xyz - v_position);
#if defined(normalFlag) && defined(tangentFlag)
	vec3 n = normalize(v_TBN[2]);
#elif defined(normalFlag)
	vec3 n = normalize(v_normal);
#else
	vec3 n = v;
#endif
	float fresnel = pow(1.0 - clamp(abs(dot(n, v)), 0.0, 1.0), max(u_rimPower, 0.01));
	float line = fract((v_position.y - u_time * u_lineSpeed) * u_lineDensity);
	float lines = 1.0 - u_lineStrength * step(0.5, line);
	float flicker = 1.0 - u_flicker * ember_hash(vec2(floor(u_time * 15.0), 0.37));
	vec3 color = u_color.rgb * ((0.35 + 1.4 * fresnel) * lines * flicker);
	float alpha = clamp(u_alpha * (0.4 + fresnel) * lines, 0.0, 1.0);
	ember_writeColor(color, vec4(color, alpha));
}
