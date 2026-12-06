// Ember3D built-in post effect "ember.grade" (F3-014): exposure, contrast, saturation and tint, then an optional
// lookup texture blended by u_lutStrength. The lookup texture is 256x16: 16 slices of 16x16 side by side, blue
// selecting the slice, red increasing to the right and green increasing down each slice (the top row is green 0).

#include "ember/post.glsl"

varying vec2 v_uv;

vec3 ember_lookUp(vec3 c)
{
	float b = c.b * 15.0;
	float slice = floor(b);
	float next = min(slice + 1.0, 15.0);
	vec2 uv = vec2((c.r * 15.0 + 0.5) / 256.0, (c.g * 15.0 + 0.5) / 16.0);
	vec3 a = texture(u_lut, uv + vec2(slice / 16.0, 0.0)).rgb;
	vec3 d = texture(u_lut, uv + vec2(next / 16.0, 0.0)).rgb;
	return mix(a, d, b - slice);
}

void main()
{
	vec3 c = texture(u_source, v_uv).rgb * u_exposure;
	c = (c - 0.5) * u_contrast + 0.5;
	c = mix(vec3(ember_luminance(c)), c, u_saturation);
	c = clamp(c * u_tint.rgb, 0.0, 1.0);
	if (u_lutStrength > 0.0) {
		c = mix(c, ember_lookUp(c), u_lutStrength);
	}
	out_FragColor = vec4(c, 1.0);
}
