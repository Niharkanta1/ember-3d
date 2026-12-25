// Ember3D "ember/occlusion_screen.frag" (F3-157): brings the occlusion up to full size, each pixel from those of the
// nearest points at half size that are on its surface, and looks for contact shadows: things so close to a surface that
// a shadow map misses them. Writes the open share and how much of the first directional light is left.
#include "ember/occlusion_view.glsl"
uniform HIGH sampler2D u_emberAoDepth;
uniform HIGH sampler2D u_emberAoFound;
uniform float u_emberAoRadius;
uniform float u_emberAoStrength;
uniform vec4 u_emberAoSun;       // towards the light, in the view; metres to look, 0 for none

float ember_openHere(ivec2 pixel, vec3 place, vec3 n)
{
	ivec2 base = pixel >> 1;
	vec2 part = vec2(pixel & 1) * 0.5;
	ivec2 last = textureSize(u_emberAoFound, 0) - 1;
	float room = 1.0 / (0.08 * u_emberAoRadius - 0.004 * place.z);
	float sum = 0.0;
	float all = 0.0;
	for (int i = 0; i < 4; i++) {
		ivec2 step = ivec2(i & 1, i >> 1);
		ivec2 at = min(base + step, last);
		vec2 found = texelFetch(u_emberAoFound, at, 0).rg;
		float off = abs(dot(n, ember_place(vec2(at * 2) + 0.5, found.y) - place));
		vec2 w = mix(1.0 - part, part, vec2(step));
		float weight = w.x * w.y * max(1e-4, 1.0 - off * room);
		sum += weight * found.x;
		all += weight;
	}
	return all > 0.0 ? clamp(sum / all, 0.0, 1.0) : 1.0;
}

const int EMBER_CONTACT_STEPS = 16;

float ember_sunHere(vec3 place, vec3 n)
{
	float towards = dot(n, u_emberAoSun.xyz);
	float pixels = u_emberAoSun.w * 0.5 * u_emberAoSize.y / (u_emberAoLens.y * (u_emberAoFlat > 0.5 ? 1.0 : -place.z));
	if (towards <= 0.0 || pixels < 2.0) {
		return 1.0;
	}
	float skin = 0.002 - 0.0015 * place.z;   // what sticks out of the surface by less is the surface itself
	float hidden = 0.0;
	for (int i = 0; i < EMBER_CONTACT_STEPS; i++) {
		float t = (float(i) + 0.5) / float(EMBER_CONTACT_STEPS);
		vec3 q = place + u_emberAoSun.xyz * (u_emberAoSun.w * t);
		vec2 p = q.xy / (u_emberAoLens.xy * (u_emberAoFlat > 0.5 ? 1.0 : -q.z)) * 0.5 + 0.5;
		if (q.z >= 0.0 || any(greaterThanEqual(abs(p - 0.5), vec2(0.5)))) {
			break;
		}
		ivec2 at = ivec2(p * u_emberAoSize);
		float away = ember_away(texelFetch(u_emberAoDepth, at, 0).r);
		float behind = -q.z - away;
		if (behind > 0.0 && behind < u_emberAoSun.w && dot(ember_place(vec2(at) + 0.5, away) - place, n) > skin) {
			hidden = 1.0 - smoothstep(0.6, 1.0, t);
			break;
		}
	}
	return 1.0 - hidden * smoothstep(0.0, 0.2, towards) * smoothstep(2.0, 6.0, pixels);
}

void main()
{
	ivec2 pixel = ivec2(gl_FragCoord.xy);
	float away = ember_away(texelFetch(u_emberAoDepth, pixel, 0).r);
	out_FragColor = vec4(1.0);
	if (away >= EMBER_NOTHING) {
		return;
	}
	vec3 place = ember_place(vec2(pixel) + 0.5, away);
	vec3 n = ember_facing(pixel, ember_toViewer(place));
	if (u_emberAoStrength > 0.0) {
		out_FragColor.r = mix(1.0, ember_openHere(pixel, place, n), u_emberAoStrength);
	}
	if (u_emberAoSun.w > 0.0) {
		out_FragColor.g = ember_sunHere(place, n);
	}
}
