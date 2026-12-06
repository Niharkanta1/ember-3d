// Ember3D internal post step of ember.glow (F3-014): keeps the pixels brighter than u_threshold (with a soft knee)
// while shrinking the picture. Assembled with glow's parameters. Each output pixel averages four bilinear taps, which
// cover the 4x4 source pixels of a quarter-size target.

#include "ember/post.glsl"

varying vec2 v_uv;

void main()
{
	vec2 o = u_texelSize;
	vec3 c = texture(u_source, v_uv + vec2(-o.x, -o.y)).rgb;
	c += texture(u_source, v_uv + vec2(o.x, -o.y)).rgb;
	c += texture(u_source, v_uv + vec2(-o.x, o.y)).rgb;
	c += texture(u_source, v_uv + vec2(o.x, o.y)).rgb;
	c *= 0.25;
	float brightness = max(c.r, max(c.g, c.b));
	float knee = u_threshold * u_softness + 0.0001;
	float soft = clamp(brightness - u_threshold + knee, 0.0, 2.0 * knee);
	soft = soft * soft / (4.0 * knee);
	float keep = max(soft, brightness - u_threshold) / max(brightness, 0.0001);
	out_FragColor = vec4(c * keep, 1.0);
}
