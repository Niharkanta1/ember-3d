// Ember3D "ember/focus_spread.frag" (F3-158): second step of ember.focus: spreads each point of the half picture over
// the disc that the lens makes of it. What is before the sharp part spreads over everything, what is behind it only
// over other things behind. Writes the colour, and how much of it is from before in alpha.
#include "ember/focus.glsl"

varying vec2 v_uv;

const int EMBER_POINTS = 32;

void main()
{
	vec2 size = vec2(textureSize(u_source, 0));
	float widest = EMBER_WIDEST * u_blur * size.y;      // in points of this picture
	vec4 here = textureLod(u_source, v_uv, 0.0);
	vec4 behind = vec4(here.rgb, 1.0) * ember_countsFor(here.rgb);
	vec4 before = vec4(0.0);
	float covers = 0.0;
	// each point of the picture turns the disc by another angle, which hides that it has few points
	float turn = 6.2832 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
	for (int i = 0; i < EMBER_POINTS; i++) {
		float r = sqrt((float(i) + 0.5) / float(EMBER_POINTS)) * widest;
		float angle = float(i) * 2.399963 + turn;
		vec4 c = textureLod(u_source, v_uv + vec2(cos(angle), sin(angle)) * r / size, 0.0);
		float w = ember_countsFor(c.rgb);
		float far = max(min(c.a, here.a), 0.0) * widest;
		behind += vec4(c.rgb, 1.0) * w * clamp(far - r + 1.0, 0.0, 1.0);
		float near = -c.a * widest;
		float part = clamp(near - r + 1.0, 0.0, 1.0) * step(0.5, near);
		before += vec4(c.rgb, 1.0) * w * part;
		covers += part;
	}
	float share = clamp(covers / float(EMBER_POINTS) * 1.6, 0.0, 1.0);
	vec3 color = behind.rgb / behind.a;
	out_FragColor = vec4(before.a > 0.0 ? mix(color, before.rgb / before.a, share) : color, share);
}
