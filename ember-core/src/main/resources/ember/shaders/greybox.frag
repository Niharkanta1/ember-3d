// Ember3D built-in shader ember.greybox, fragment stage (F3-170): the light of ember.ground on plain colours, with a line
// at every metre and a fine one at every quarter, from texture coordinates in metres. Fine lines go before they flicker.
#define EMBER_GROUND_COLOR
#ifdef GL_ES
#undef MED
#define MED highp   // metres along a long wall are too coarse in medium precision
#endif
#include "ember/lights.glsl"

#ifdef textureFlag
// How much of a line runs through this point; at is in units of the lines, wide in pixels.
float ember_line(vec2 at, float wide)
{
	vec2 pixel = max(fwidth(at), vec2(1e-5));
	vec2 off = abs(fract(at - 0.5) - 0.5) / pixel;
	vec2 on = clamp(wide * 0.5 + 0.5 - off, 0.0, 1.0) * clamp(1.5 - pixel * 4.0, 0.0, 1.0);
	return max(on.x, on.y);
}
#endif

vec4 ember_groundColor()
{
	vec4 color = getBaseColor();
#ifdef textureFlag
	float line = max(ember_line(v_texCoord0, 1.8) * u_lines, ember_line(v_texCoord0 * 4.0, 1.0) * u_lines * 0.35);
	color.rgb *= 1.0 - line;
#endif
	return color;
}

#include "ember/ground.frag"
