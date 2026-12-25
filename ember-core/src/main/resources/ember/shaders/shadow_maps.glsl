// Ember3D shader chunk "ember/shadow_maps.glsl" (F3-155), fragment stage: the shadows of the semirealistic tier. The
// sun has up to four maps, sharp near the camera and coarse far away; a few lamps have one each. All are squares in two
// pictures of depths (ShadowMaps.java). ember/shadows.glsl includes it.

#ifdef emberOcclusionFlag
#include "ember/occlusion.glsl"
#endif

// Where a point is on a map (x, y and depth from 0 to 1), and how its depth goes on along the flat surface around it.
// dx and dy are two directions along that surface.
void ember_onMap(mat4 map, vec3 dx, vec3 dy, out vec3 at, out vec2 slope, out float away)
{
	vec4 p = map * vec4(v_position, 1.0);
	vec4 a = map * vec4(dx, 0.0);
	vec4 b = map * vec4(dy, 0.0);
	vec3 q = p.xyz / p.w;
	vec3 u = (a.xyz - q * a.w) / p.w;
	vec3 v = (b.xyz - q * b.w) / p.w;
	float det = u.x * v.y - u.y * v.x;
	slope = abs(det) <= 1e-4 * length(u.xy) * length(v.xy) ? vec2(0.0)
			: vec2(v.y * u.z - u.y * v.z, u.x * v.z - v.x * u.z) / det;
	at = q * 0.5 + 0.5;
	away = p.w;
}

// Whether light reaches the surface at the middle of a point of a map.
float ember_reaches(HIGH sampler2D map, vec2 corner, float size, vec2 point, vec3 at, vec2 slope, float bias)
{
	point = clamp(point, vec2(0.0), vec2(size - 1.0));
	float z = at.z + dot(slope, (point + 0.5) / size - at.xy);
	return step(z - bias, texelFetch(map, ivec2(corner + point), 0).r);
}

// The lit part of a square of 2 x 2 points, from nine of them.
float ember_nine(HIGH sampler2D map, vec2 corner, float size, vec3 at, vec2 slope, float bias)
{
	vec2 p = at.xy * size - 1.0;
	vec2 base = floor(p);
	vec2 part = p - base;
	float lit = 0.0;
	for (int y = 0; y < 3; y++) {
		float wy = y == 0 ? 1.0 - part.y : y == 1 ? 1.0 : part.y;
		for (int x = 0; x < 3; x++) {
			float wx = x == 0 ? 1.0 - part.x : x == 1 ? 1.0 : part.x;
			lit += wx * wy * ember_reaches(map, corner, size, base + vec2(float(x), float(y)), at, slope, bias);
		}
	}
	return lit * 0.25;
}

// Limits the slope where light only grazes the surface, and says how much more bias it needs there: a curved one strays
// from "flat to the point" by more. "steep" is the slope of a surface that light meets at 45 degrees.
float ember_graze(inout vec2 slope, float steep)
{
	float tangent = length(slope) / steep;
	slope *= min(1.0, 24.0 / max(tangent, 1e-6));   // flat ground at 2.4 degrees; SceneLights.grazing for less
	return clamp(tangent - 1.0, 1.0, 6.0);
}

#ifdef emberCascadesFlag

uniform HIGH sampler2D u_emberSunMap;   // OpenGL ES reads eight bits without it
uniform mat4 u_emberSun[4];
uniform vec4 u_emberSunSquare[4];   // its corner in points, the bias, and the soft edge in points for a whole depth
uniform vec3 u_emberSunSize;        // how many maps, points along a side, and the shadows' strength
uniform float u_emberSunShow;       // 1: each map in a colour, for the editor

const float EMBER_WIDEST = 12.0;    // points of a soft edge to each side

float ember_sunMap(int i, vec3 dx, vec3 dy)
{
	vec3 at;
	vec2 slope;
	float away;
	mat4 m = u_emberSun[i];
	ember_onMap(m, dx, dy, at, slope, away);
	float across = length(vec3(m[0][0], m[1][0], m[2][0]));
	float along = length(vec3(m[0][2], m[1][2], m[2][2]));
	float size = u_emberSunSize.y;
	vec4 square = u_emberSunSquare[i];
	float bias = square.z * ember_graze(slope, along / across);
	float lit = ember_nine(u_emberSunMap, square.xy, size, at, slope, bias);
#ifndef EMBER_SHADOW_STEPPED
	// The farther the thing is that casts it, the softer the edge: look for such things, then ask as wide as they need.
	vec2 pixel = mod(floor(gl_FragCoord.xy), 4.0);
	float turn = mod(pixel.x * 5.0 + pixel.y * 11.0, 16.0) * 0.39269908;
	float reach = min(EMBER_WIDEST, square.w * 0.3);
	if (reach > 1.0) {
		float sum = 0.0;
		float found = 0.0;
		for (int k = 0; k < 12; k++) {
			float angle = float(k) * 2.39996323 + turn;
			vec2 point = floor(at.xy * size + vec2(cos(angle), sin(angle)) * sqrt((float(k) + 0.5) / 12.0) * reach);
			float z = at.z + dot(slope, (point + 0.5) / size - at.xy);
			float d = texelFetch(u_emberSunMap, ivec2(square.xy + clamp(point, vec2(0.0), vec2(size - 1.0))), 0).r;
			if (d < z - bias) {
				sum += z - d;
				found += 1.0;
			}
		}
		float radius = found > 0.0 ? min(EMBER_WIDEST, sum / found * square.w) : 0.0;
		if (radius > 1.0) {
			float soft = 0.0;
			for (int k = 0; k < 16; k++) {
				float angle = float(k) * 2.39996323 + turn;
				vec2 way = vec2(cos(angle), sin(angle)) * sqrt((float(k) + 0.5) / 16.0) * radius;
				soft += ember_reaches(u_emberSunMap, square.xy, size, floor(at.xy * size + way), at, slope, bias);
			}
			lit = mix(lit, soft / 16.0, smoothstep(1.0, 2.0, radius));
		}
	}
#endif
	return lit;
}

// How much of a map's shadow counts here: all in its middle, none from its edge on, where the next one goes on.
float ember_sunPart(int i)
{
	vec3 p = abs((u_emberSun[i] * vec4(v_position, 1.0)).xyz);
	float edge = 1.0 - 2.0 * (EMBER_WIDEST + 2.0) / u_emberSunSize.y;
	return p.z >= 1.0 ? 0.0 : 1.0 - smoothstep(edge - 0.1, edge, max(p.x, p.y));
}

float getShadow()
{
	vec3 dx = dFdx(v_position);
	vec3 dy = dFdy(v_position);
	dx /= max(length(dx), 1e-9);
	dy /= max(length(dy), 1e-9);
	float dark = 0.0;
	float left = 1.0;
	int count = int(u_emberSunSize.x + 0.5);
	for (int i = 0; i < 4; i++) {
		if (i >= count || left < 0.01) {
			break;
		}
		float part = ember_sunPart(i);
		if (part > 0.0) {
			dark += left * part * (1.0 - ember_sunMap(i, dx, dy));
			left *= 1.0 - part;
		}
	}
#ifdef emberOcclusionFlag
	return min(1.0 - dark, ember_contact());   // what is too near for the maps (F3-157)
#else
	return 1.0 - dark;
#endif
}

#define EMBER_SHADOW_FADE(s) mix(1.0, (s), u_emberSunSize.z)

// White, or the colour of the map that is read here.
vec3 ember_sunColour()
{
	if (u_emberSunShow < 0.5) {
		return vec3(1.0);
	}
	vec3 colour = vec3(0.0);
	float left = 1.0;
	for (int i = 0; i < int(u_emberSunSize.x + 0.5); i++) {
		float part = ember_sunPart(i);
		colour += left * part * (i == 0 ? vec3(1.0, 0.35, 0.3) : i == 1 ? vec3(0.35, 1.0, 0.35)
				: i == 2 ? vec3(0.35, 0.5, 1.0) : vec3(1.0, 0.9, 0.3));
		left *= 1.0 - part;
	}
	return colour + left;
}
#define EMBER_SUN_COLOUR ember_sunColour()

#endif // emberCascadesFlag

uniform HIGH sampler2D u_emberLampMap;   // OpenGL ES reads eight bits without it
#ifndef EMBER_LAMP_MAPS
#define EMBER_LAMP_MAPS 20            // on LOW_POLY 1, for a spot light (F3-167)
#endif
uniform mat4 u_emberLamp[EMBER_LAMP_MAPS];         // 8 spot lights, then six sides for each of 2 point lights
uniform vec4 u_emberLampSquare[EMBER_LAMP_MAPS];   // corner and side in points, and how much of the shadow there is
uniform vec2 u_emberLampLens[EMBER_LAMP_MAPS];     // depth's change with distance, and the tangent of half the angle

float ember_lampMap(int i, vec3 dx, vec3 dy)
{
	vec3 at;
	vec2 slope;
	float away;
#if EMBER_LAMP_MAPS == 1
	vec4 on = u_emberLamp[0] * vec4(v_position, 1.0);
	if (on.w <= 0.0 || max(abs(on.x), abs(on.y)) >= on.w) {   // most of a view is outside it
		return 1.0;
	}
#endif
	ember_onMap(u_emberLamp[i], dx, dy, at, slope, away);
	vec4 square = u_emberLampSquare[i];
	vec2 lens = u_emberLampLens[i];
	if (away <= 0.0 || square.w <= 0.0 || any(greaterThan(abs(at.xy - 0.5), vec2(0.5)))) {
		return 1.0;
	}
	at.z = min(at.z, 0.99999);
	float metre = lens.x / (away * away);        // depth of a metre there
	float width = 2.0 * away * lens.y;           // metres across the map there
	float bias = max(0.005, 0.35 * width / square.z) * ember_graze(slope, metre * width) * metre;
#if EMBER_LAMP_MAPS == 1
	bias += 5e-5;   // phones keep depths less exactly: the floor would shade itself
	// four points, half of one to each side, as LOW_POLY has for the sun
	vec2 p = at.xy * square.z - 0.5;
	vec2 low = floor(p);
	vec2 part = p - low;
	float lit = mix(mix(ember_reaches(u_emberLampMap, square.xy, square.z, low, at, slope, bias),
			ember_reaches(u_emberLampMap, square.xy, square.z, low + vec2(1.0, 0.0), at, slope, bias), part.x),
			mix(ember_reaches(u_emberLampMap, square.xy, square.z, low + vec2(0.0, 1.0), at, slope, bias),
			ember_reaches(u_emberLampMap, square.xy, square.z, low + vec2(1.0), at, slope, bias), part.x), part.y);
#else
	float lit = ember_nine(u_emberLampMap, square.xy, square.z, at, slope, bias);
#endif
#ifdef EMBER_SHADOW_STEPPED
	lit = step(0.5, lit);
#endif
	return mix(1.0, lit, square.w);
}

// The shadow of a lamp: "place" is a spot light's 0 to 7, or the first of a point light's six sides, and "d" the way from
// the lamp to this point.
float ember_lampShadow(int place, vec3 d, vec3 dx, vec3 dy)
{
#if EMBER_LAMP_MAPS > 8
	if (place >= 8) {
		vec3 a = abs(d);
		place += a.x >= a.y && a.x >= a.z ? (d.x > 0.0 ? 0 : 1) : a.y >= a.z ? (d.y > 0.0 ? 2 : 3) : d.z > 0.0 ? 4 : 5;
	}
#endif
	return ember_lampMap(place, dx / max(length(dx), 1e-9), dy / max(length(dy), 1e-9));
}

#if !defined(emberLampsFlag) && EMBER_LAMP_MAPS == 1
uniform vec4 u_emberLampAt;   // the place of the spot light that has the shadow; w: 1 when there is one

float ember_oneShadow;        // its shadow here, looked up before the loop: inside it phones take far longer

void ember_findSpotShadow()
{
	vec3 dx = dFdx(v_position);
	vec3 dy = dFdy(v_position);
	ember_oneShadow = u_emberLampAt.w < 0.5 ? 1.0 : ember_lampShadow(0, vec3(0.0), dx, dy);
}

// The shadow of a spot light of a model's slots, which is known by its place.
float ember_spotShadow(vec3 place)
{
	vec3 d = place - u_emberLampAt.xyz;
	return dot(d, d) > 1e-6 ? 1.0 : ember_oneShadow;
}
#define EMBER_SPOT_SHADOW(place) ember_spotShadow(place)
#endif
