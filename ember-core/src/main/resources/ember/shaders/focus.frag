// Ember3D built-in post effect "ember.focus" (F3-158): depth of field. Sharp from u_distance - u_range to u_distance +
// u_range metres, blurred before and behind; u_blur is how much. u_glow has the blurred picture at half size
// (ember/focus_half.frag, ember/focus_spread.frag, run by PostChain.java).
#include "ember/focus.glsl"

uniform sampler2D u_glow;
varying vec2 v_uv;

void main()
{
	vec3 sharp = textureLod(u_source, v_uv, 0.0).rgb;
	vec2 t = 1.0 / vec2(textureSize(u_glow, 0));
	// the mean of four points, which takes the grain of the turned discs away
	vec4 blurred = 0.25 * (textureLod(u_glow, v_uv + t * vec2(0.5, 0.5), 0.0)
			+ textureLod(u_glow, v_uv + t * vec2(-0.5, 0.5), 0.0)
			+ textureLod(u_glow, v_uv + t * vec2(0.5, -0.5), 0.0)
			+ textureLod(u_glow, v_uv + t * vec2(-0.5, -0.5), 0.0));
	float pixels = abs(ember_unsharp(textureLod(u_depth, v_uv, 0.0).r)) * EMBER_WIDEST * u_blur / u_texelSize.y;
	float share = smoothstep(0.5, 2.5, pixels);
	out_FragColor = vec4(mix(sharp, blurred.rgb, share + blurred.a - share * blurred.a), 1.0);
}
