// Ember3D "ember/occlusion_find.frag" (F3-157): how much of the surroundings each point sees, at half size, after
// "Practical Realtime Strategies for Accurate Indirect Occlusion" (Jimenez and others, 2016). Through each point go a
// few planes that contain the line of sight; in each, the highest things within reach to both sides leave an arc open.
// Writes the open share and the distance. The pattern of 4 x 4 points is taken out by ember/occlusion_smooth.frag.
#include "ember/occlusion_view.glsl"
#include "ember/functions.glsl"
uniform HIGH sampler2D u_emberAoAway;
uniform vec3 u_emberAoReach;     // metres; points of this picture for a metre at a distance of 1; the most points

float ember_corner(float cosine)
{
	return acos(clamp(cosine, -1.0, 1.0));
}

void main()
{
	ivec2 here = ivec2(gl_FragCoord.xy);
	float away = texelFetch(u_emberAoAway, here, 0).r;
	out_FragColor = vec4(1.0, away, 0.0, 1.0);
	if (away >= EMBER_NOTHING) {
		return;
	}
	float metre = u_emberAoFlat > 0.5 ? u_emberAoReach.y : u_emberAoReach.y / away;
	float reach = min(u_emberAoReach.x * metre, u_emberAoReach.z);
	if (reach <= 1.5) {
		return;
	}
	float metres = reach / metre;
	vec3 place = ember_place(vec2(here * 2) + 0.5, away);
	vec3 v = ember_toViewer(place);
	vec3 n = ember_facing(here * 2, v);
	ivec2 size = textureSize(u_emberAoAway, 0);
	float turn = float(((here.x + here.y & 3) << 2) + (here.x & 3)) / 16.0;
	float start = float(here.y - here.x & 3) / 4.0;
	float lost = 0.0;
	for (int i = 0; i < EMBER_AO_PLANES; i++) {
		float angle = (float(i) + turn) * M_PI / float(EMBER_AO_PLANES);
		vec2 way = vec2(cos(angle), sin(angle));
		vec3 across = vec3(way, 0.0) - v * dot(vec3(way, 0.0), v);
		vec3 axis = normalize(cross(vec3(way, 0.0), v));
		vec3 inPlane = n - axis * dot(n, axis);
		float share = max(length(inPlane), 1e-4);
		float leaning = (dot(across, inPlane) < 0.0 ? -1.0 : 1.0) * ember_corner(dot(inPlane, v) / share);
		vec2 floors = vec2(cos(leaning + 0.5 * M_PI), cos(leaning - 0.5 * M_PI));
		vec2 highest = floors;
		for (int k = 0; k < EMBER_AO_STEPS; k++) {
			float s = (float(k) + start + 0.125) / float(EMBER_AO_STEPS);
			vec2 off = way * (1.0 + s * s * (reach - 1.0));
			for (int side = 0; side < 2; side++) {
				ivec2 at = here + ivec2(round(side == 0 ? off : -off));
				if (any(lessThan(at, ivec2(0))) || any(greaterThanEqual(at, size))) {
					continue;
				}
				vec3 to = ember_place(vec2(at * 2) + 0.5, texelFetch(u_emberAoAway, at, 0).r) - place;
				float far = length(to);
				float counts = clamp(2.6 - 2.6 * far / metres, 0.0, 1.0);   // less over the last 0.6 of the reach
				// Only what clearly rises above the surface: ground at a flat angle is metres off after rounding to a
				// whole point, and a round thing made of flat faces has no folds.
				counts *= smoothstep(0.02, 0.1, dot(to, n) / max(far, 1e-5));
				float high = mix(floors[side], dot(to, v) / max(far, 1e-5), counts);
				highest[side] = max(highest[side], high);
			}
		}
		float a = -ember_corner(highest.y);
		float b = ember_corner(highest.x);
		float c = cos(leaning);
		float s = sin(leaning);
		// of the light that open ground would get from this plane; over all planes that is 1, in a single one it is not
		lost += share * (c + leaning * s
				- 0.25 * (2.0 * c + 2.0 * (a + b) * s - cos(2.0 * a - leaning) - cos(2.0 * b - leaning)));
	}
	// may be below 0 here: only the mean of the whole pattern is a share
	out_FragColor.r = 1.0 - lost / float(EMBER_AO_PLANES) * smoothstep(1.5, 4.0, reach);
}
