// Ember3D built-in shader ember.sight, fragment stage (F3-163): the glass of a red dot sight. The dot is as far away as
// the world: it is at one place of the screen, "at" (0 to 1 from the bottom left), wherever the glass moves, and is seen
// only through the glass. "size" is its radius as a share of the screen's height. Use it with blend alpha.
#include "ember/output.glsl"
#include "ember/screen.glsl"

void main()
{
	vec2 off = ember_screenUV() - u_at;
	off.x *= u_screenSize.x / u_screenSize.y;
	float away = length(off) / max(u_size, 1e-5);
	float dot = 1.0 - smoothstep(0.75, 1.1, away);
	float glow = 0.22 * exp(-0.5 * away * away * 0.25);
	float light = clamp(dot + glow, 0.0, 1.0);
	vec3 color = mix(u_glass.rgb, u_color.rgb * u_brightness, light);
	float alpha = max(u_glass.a, light);
	ember_writeColor(color, vec4(color, alpha));
}
