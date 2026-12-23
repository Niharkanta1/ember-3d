// Ember3D internal post step of ember.glow (F3-014): keeps the pixels brighter than u_threshold (with a soft knee)
// while shrinking the picture. Assembled with glow's parameters. Each output pixel averages four bilinear taps, which
// cover the 4x4 source pixels of a quarter-size target.
// On bright targets (F3-153) it keeps light: that above twice the threshold, after the exposure, so that a white wall in
// the sun does not shine with the threshold that suits LOW_POLY. Single bright pixels count less, or they would flicker.

#include "ember/post.glsl"
#ifdef EMBER_HDR
#include "ember/exposure.glsl"
#endif

varying vec2 v_uv;

vec3 ember_kept(vec3 c, float brightness, float threshold)
{
	float knee = threshold * u_softness + 0.0001;
	float soft = clamp(brightness - threshold + knee, 0.0, 2.0 * knee);
	soft = soft * soft / (4.0 * knee);
	return c * max(soft, brightness - threshold) / max(brightness, 0.0001);
}

#ifdef EMBER_HDR
vec4 ember_tap(vec2 at)
{
	vec3 c = min(ember_toLight(texture(u_source, at).rgb), vec3(1000.0));
	float weight = 1.0 / (1.0 + max(c.r, max(c.g, c.b)));
	return vec4(c * weight, weight);
}
#endif

void main()
{
	vec2 o = u_texelSize;
#ifdef EMBER_HDR
	o *= 0.5;   // to half the size
	vec4 sum = ember_tap(v_uv + vec2(-o.x, -o.y)) + ember_tap(v_uv + vec2(o.x, -o.y))
			+ ember_tap(v_uv + vec2(-o.x, o.y)) + ember_tap(v_uv + vec2(o.x, o.y));
	vec3 c = sum.rgb / sum.a;
	float brightness = max(c.r, max(c.g, c.b)) * ember_exposure();
	out_FragColor = vec4(ember_kept(c, brightness, u_threshold * 2.0), 1.0);
#else
	vec3 c = texture(u_source, v_uv + vec2(-o.x, -o.y)).rgb;
	c += texture(u_source, v_uv + vec2(o.x, -o.y)).rgb;
	c += texture(u_source, v_uv + vec2(-o.x, o.y)).rgb;
	c += texture(u_source, v_uv + vec2(o.x, o.y)).rgb;
	c *= 0.25;
	out_FragColor = vec4(ember_kept(c, max(c.r, max(c.g, c.b)), u_threshold), 1.0);
#endif
}
