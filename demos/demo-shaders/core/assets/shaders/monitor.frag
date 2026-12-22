// Demo monitor (F3-123): shows a view's texture on a box, placed by its world position, as the demo's models have no
// texture coordinates. The texture's first row is the picture's upper edge, as in a file.
#include "ember/output.glsl"

void main()
{
	vec3 p = v_position - u_corner;
	vec2 uv = vec2(dot(p, u_across) / dot(u_across, u_across), 1.0 - p.y / u_height);
	vec3 picture = texture2D(u_screen, clamp(uv, 0.0, 1.0)).rgb;
	picture *= 0.92 + 0.08 * sin(uv.y * u_lines * 6.2831853);
	out_FragColor = vec4(picture, 1.0);   // the picture is a finished one: no light, no gamma correction
}
