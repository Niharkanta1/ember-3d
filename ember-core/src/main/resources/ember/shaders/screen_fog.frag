// Ember3D shader chunk "ember/screen_fog.frag" (F3-167): lit fog as LOW_POLY has it, in a small picture that is laid
// over the finished one (ember/fog_over.glsl). The fog between the eye and what the depth shows is worked out in one
// go: how much it hides, the light of the strongest lamps along the way, and with EMBER_FOG_STEPS eight places that ask
// whether the sun reaches them. It writes the root of the light, as few devices have more than eight bits here, and what
// is left of what is behind it. ScreenFog.java has the same sums for its tests.

#include "ember/screen_fog.glsl"

#define LAMPS 8
#define STEPS 8

#ifdef EMBER_FOG_STEPS
// Where the first step lies, of 16 places: every 4 x 4 points have them all, and every second one of every second row
// four that are evenly apart, as ember/fog_over.glsl may read just these.
const int GRAIN[16] = int[16](0, 2, 4, 6, 3, 1, 7, 5, 8, 10, 12, 14, 11, 9, 15, 13);
#endif

uniform HIGH sampler2D u_depth;
uniform vec3 u_emberFogTint;
uniform vec3 u_emberFogAmbient;
uniform float u_emberFogForward;
uniform vec4 u_emberFogSunWay[2];    // to the light; w: 1 when it is there
uniform vec3 u_emberFogSunColor[2];
uniform vec4 u_emberFogLamp[LAMPS];        // place and range
uniform vec3 u_emberFogLampColor[LAMPS];
uniform vec4 u_emberFogLampCone[LAMPS];    // as in ember/lamps.glsl: 0, 0, 0, 1 for a point light
uniform int u_emberFogLamps;
#ifdef EMBER_FOG_STEPS
uniform HIGH sampler2D u_emberFogSunMap;
uniform mat4 u_emberFogSunMatrix;
uniform vec3 u_emberFogSunShadow;    // how strong it is, 0 for none; the bias; how far from the eye it goes
#endif

varying vec2 v_uv;

// How much of its light fog sends on by an angle with this cosine; over all angles it adds up to 1.
float ember_fogPhase(float g, float cosine)
{
	float d = 1.0 + g * g - 2.0 * g * cosine;
	return (1.0 - g * g) / (12.5663706 * d * sqrt(d));
}

// What a lamp sends to the eye along the way: all of 1 / (1 + distance²) at once, with the fog where it is nearest.
vec3 ember_fogLamp(int i, vec3 way, float far)
{
	vec4 lamp = u_emberFogLamp[i];
	vec4 cone = u_emberFogLampCone[i];
	vec3 q = u_emberFogEye - lamp.xyz;
	float b = dot(way, q);
	float at = clamp(-b, 0.0, far);
	float chord = 1e6;
	float scale = length(cone.xyz);
	if (scale > 0.0) {   // where the way comes nearest to the middle of the cone, and how long it is in it
		vec3 axis = cone.xyz / scale;
		float along = dot(axis, way);
		float apart = max(1.0 - along * along, 0.01);
		float s = clamp((dot(axis, q) - along * b) / apart, 0.05, lamp.w);
		at = clamp(s * along - b, 0.0, far);
		float edge = clamp(-cone.w / scale, 0.02, 0.9999);
		chord = 1.2 * s * sqrt(1.0 - edge * edge) / (edge * sqrt(apart));
	}
	vec3 d = lamp.xyz - (u_emberFogEye + way * at);
	float dist2 = max(dot(d, d), 1e-6);
	float share = dist2 / (lamp.w * lamp.w);
	if (share >= 1.0) {
		return vec3(0.0);
	}
	share *= share;
	float end = 1.0 - share * share;
	vec3 l = d * inversesqrt(dist2);
	float a = clamp(cone.w - dot(l, cone.xyz), 0.0, 1.0);
	float wide = sqrt(1.0 + max(dot(q, q) - b * b, 0.0));
	float sum = min((atan((far + b) / wide) - atan(b / wide)) / wide, chord / (1.0 + dist2));
	float y = u_emberFogEye.y + way.y * at;
	float here = y < u_emberFogBody.z ? u_emberFogBody.x * exp(-u_emberFogBody.y * max(y, 0.0)) : 0.0;
	float left = exp(-u_emberFogBody.x * ember_fogAlong(u_emberFogEye.y, y, at));
	float phase = scale > 0.0 ? ember_fogPhase(u_emberFogForward * 0.5, dot(way, l)) : 0.0795775;
	return u_emberFogLampColor[i] * (sum * end * end * a * a * here * left * phase);
}

#ifdef EMBER_FOG_STEPS
float ember_fogSun(vec3 p)
{
	vec4 s = u_emberFogSunMatrix * vec4(p, 1.0);
	vec3 at = s.xyz / s.w * 0.5 + 0.5;
	if (any(greaterThan(abs(at - 0.5), vec3(0.499)))) {
		return 1.0;
	}
	const vec4 shifts = vec4(1.0, 1.0 / 255.0, 1.0 / 65025.0, 1.0 / 16581375.0);
	return step(at.z, dot(texture(u_emberFogSunMap, at.xy), shifts) + u_emberFogSunShadow.y);
}
#endif

void main()
{
	vec4 along = ember_fogWay(v_uv, texture(u_depth, v_uv).r);
	vec3 way = along.xyz;
	float far = along.w;
	float hidden = ember_fogHidden(along);
	float sunny = 1.0;
#ifdef EMBER_FOG_STEPS
	if (u_emberFogSunShadow.x > 0.0 && hidden > 0.0) {
		// from where the fog begins; each picture point begins a little farther on, or the steps would show
		float begin = u_emberFogEye.y > u_emberFogBody.z && way.y < 0.0 ? (u_emberFogBody.z - u_emberFogEye.y) / way.y : 0.0;
		float end = min(far, u_emberFogSunShadow.z);
		float each = max(end - begin, 0.0) / float(STEPS);
		float at = begin + each * (float(GRAIN[(int(gl_FragCoord.y) & 3) * 4 + (int(gl_FragCoord.x) & 3)]) + 0.5) / 16.0;
		float all = 0.0;
		float lit = 0.0;
		for (int i = 0; i < STEPS; i++) {
			vec3 q = u_emberFogEye + way * at;
			float part = exp(-u_emberFogBody.y * max(q.y, 0.0))
					* exp(-u_emberFogBody.x * ember_fogAlong(u_emberFogEye.y, q.y, at));
			all += part;
			lit += part * ember_fogSun(q);
			at += each;
		}
		float near = ember_fogHidden(vec4(way, end)) / hidden;   // behind it all is lit
		sunny = 1.0 - (1.0 - lit / max(all, 1e-6)) * min(near, 1.0) * u_emberFogSunShadow.x;
	}
#endif
	vec3 light = u_emberFogAmbient;
	for (int i = 0; i < 2; i++) {
		vec4 sun = u_emberFogSunWay[i];
		if (sun.w > 0.0) {
			light += u_emberFogSunColor[i] * (ember_fogPhase(u_emberFogForward, dot(way, sun.xyz)) * (i == 0 ? sunny : 1.0));
		}
	}
	light *= hidden;
	for (int i = 0; i < u_emberFogLamps; i++) {
		light += ember_fogLamp(i, way, far);
	}
	out_FragColor = vec4(sqrt(max(light * u_emberFogTint, vec3(0.0))), 1.0 - hidden);
}
