// Ember3D built-in post effect "ember.glow" (F3-014): adds the blurred bright pixels (u_glow, made by the engine's
// bright and blur steps) back onto the picture. Emissive materials above the threshold glow.

#ifdef EMBER_HDR
#include "ember/exposure.glsl"
#endif

uniform sampler2D u_glow;
varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	vec3 g = texture(u_glow, v_uv).rgb;
#ifdef EMBER_HDR
	// light, of five sizes added up (F3-153)
	out_FragColor = vec4(ember_toScreen(ember_toLight(c) + g * u_tint.rgb * u_intensity * 0.12), 1.0);
#else
	out_FragColor = vec4(c + g * u_tint.rgb * u_intensity, 1.0);
#endif
}
