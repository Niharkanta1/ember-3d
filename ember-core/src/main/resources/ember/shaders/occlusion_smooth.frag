// Ember3D "ember/occlusion_smooth.frag" (F3-157): the mean of 4 x 4 points (the outer ones of 5 x 5 count half), which
// takes the pattern of ember/occlusion_find.frag out; of the same surface only, so nothing runs over an edge.
#include "ember/occlusion_view.glsl"
uniform HIGH sampler2D u_emberAoFound;
uniform float u_emberAoRadius;

void main()
{
	ivec2 here = ivec2(gl_FragCoord.xy);
	vec2 found = texelFetch(u_emberAoFound, here, 0).rg;
	out_FragColor = vec4(found, 0.0, 1.0);
	if (found.y >= 1e4) {
		return;
	}
	vec3 place = ember_place(vec2(here * 2) + 0.5, found.y);
	vec3 n = ember_facing(here * 2, ember_toViewer(place));
	float room = 1.0 / (0.08 * u_emberAoRadius + 0.004 * found.y);
	ivec2 last = textureSize(u_emberAoFound, 0) - 1;
	float sum = 0.0;
	float all = 0.0;
	for (int y = -2; y <= 2; y++) {
		for (int x = -2; x <= 2; x++) {
			ivec2 at = clamp(here + ivec2(x, y), ivec2(0), last);
			vec2 other = texelFetch(u_emberAoFound, at, 0).rg;
			float off = abs(dot(n, ember_place(vec2(at * 2) + 0.5, other.y) - place));
			float w = max(0.0, 1.0 - off * room) * (abs(x) == 2 ? 0.5 : 1.0) * (abs(y) == 2 ? 0.5 : 1.0);
			sum += w * other.x;
			all += w;
		}
	}
	out_FragColor.r = all > 0.0 ? sum / all : found.x;
}
