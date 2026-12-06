// demo-shaders: a post effect written in the game (F3-014). Old-monitor scanlines with a slight barrel curve; outside
// the curved screen is black. Reads the picture so far from u_source.

#include "ember/post.glsl"

varying vec2 v_uv;

void main()
{
	vec2 centred = v_uv * 2.0 - 1.0;
	vec2 uv = (centred * (1.0 + u_curve * dot(centred, centred))) * 0.5 + 0.5;
	if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
		out_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
		return;
	}
	vec3 c = texture(u_source, uv).rgb;
	float line = 0.5 + 0.5 * cos(uv.y * u_lineCount * 6.2831853);
	c *= 1.0 - u_darkness * line;
	c *= 1.0 + u_flicker * sin(u_time * 50.0);   // an old monitor's flicker; off by default (flicker 0)
	out_FragColor = vec4(c, 1.0);
}
