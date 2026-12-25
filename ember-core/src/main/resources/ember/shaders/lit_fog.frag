// Ember3D shader chunk "ember/lit_fog.frag" (F3-166): one slab of the lit fog's cells: how much sun, moon and lamps
// shine into it towards the eye, and how much it hides. LitFogCells.java lays the slabs over each other from the front
// to the back by blending, and keeps the picture after each one; ember/fog.glsl reads them.
#define emberCascadesFlag
#define emberCloudShadowFlag
#define EMBER_CLOUDS_COARSE
#define EMBER_DIFFUSE_TERM(x) (x)
vec3 v_position;                      // the place that the chunks below ask about
#include "ember/shadow_maps.glsl"
#include "ember/lamps.glsl"
#include "ember/clouds.glsl"

varying vec3 v_near;
varying vec3 v_far;

uniform vec4 u_emberFogSlab;          // from and to which depth, near and far plane
uniform vec4 u_emberFogBody;          // thickness, 1.0986 / height, top, uneven
uniform vec4 u_emberFogDrift;         // 1 / metres of the noise, how far it has drifted, forward
uniform vec3 u_emberFogTint;
uniform vec3 u_emberFogAmbient;
uniform vec4 u_emberFogSunWay[4];     // to the light; w: 1 when it is there
uniform vec3 u_emberFogSunColor[4];
uniform float u_emberFogSunShadow;    // whether the first one has a map
uniform vec4 u_emberFogVolume[80];    // five for each: its axes and its middle on them; half size and thickness; edge
uniform int u_emberFogVolumes;
uniform int u_emberFogInSlab;         // a bit for each volume that reaches into this slab

float ember_fogThickness(vec3 p)
{
	float d = u_emberFogBody.x * exp(-max(p.y, 0.0) * u_emberFogBody.y);
	for (int i = 0; i < u_emberFogVolumes; i++) {
		if ((u_emberFogInSlab >> i & 1) == 0) {
			continue;
		}
		vec4 at = vec4(p, 1.0);
		vec3 q = vec3(dot(u_emberFogVolume[i * 5], at), dot(u_emberFogVolume[i * 5 + 1], at),
				dot(u_emberFogVolume[i * 5 + 2], at));
		vec4 shape = u_emberFogVolume[i * 5 + 3];
		vec4 more = u_emberFogVolume[i * 5 + 4];
		vec3 inside = shape.xyz - abs(q);
		float deep = more.y > 0.5 ? (1.0 - length(q / shape.xyz)) * min(shape.x, min(shape.y, shape.z))
				: min(inside.x, min(inside.y, inside.z));
		d += shape.w * smoothstep(0.0, more.x, deep);
	}
	return d * (1.0 - smoothstep(u_emberFogBody.z - min(2.0, u_emberFogBody.z * 0.25), u_emberFogBody.z, p.y));
}

// The slow clouds in it: how much of the thickness is there.
float ember_fogLumps(vec3 p)
{
	vec2 up = vec2(0.61, 0.37) * p.y;
	float lumps = textureLod(u_emberClouds, (p.xz + up) * u_emberFogDrift.x + u_emberFogDrift.yz, 0.0).g
			+ textureLod(u_emberClouds, (p.zx - up.yx) * u_emberFogDrift.x * 1.7 - u_emberFogDrift.yz, 0.0).r;
	return 1.0 + u_emberFogBody.w * (lumps - 1.0);
}

// Whether the sun reaches a place, from the first map that has it.
float ember_fogSun(vec3 p)
{
	int count = int(u_emberSunSize.x + 0.5);
	for (int i = 0; i < 4; i++) {
		if (i >= count) {
			break;
		}
		vec3 q = (u_emberSun[i] * vec4(p, 1.0)).xyz;
		if (all(lessThan(abs(q), vec3(0.98)))) {
			vec2 point = floor((q.xy * 0.5 + 0.5) * u_emberSunSize.y);
			return step(q.z * 0.5 + 0.5 - u_emberSunSquare[i].z,
					texelFetch(u_emberSunMap, ivec2(u_emberSunSquare[i].xy + point), 0).r);
		}
	}
	return 1.0;
}

// How much of its light fog sends on by an angle with this cosine; over all angles it adds up to 1.
float ember_fogPhase(float g, float cosine)
{
	float d = 1.0 + g * g - 2.0 * g * cosine;
	return (1.0 - g * g) / (12.5663706 * d * sqrt(d));
}

void main()
{
	float from = u_emberFogSlab.x;
	float to = u_emberFogSlab.y;
	vec3 way = (v_far - v_near) / (u_emberFogSlab.w - u_emberFogSlab.z);   // for each metre of depth
	vec3 middle = v_near + way * ((from + to) * 0.5 - u_emberFogSlab.z);
	float thick = to - from;
	float length_ = thick * length(way);
	vec3 ray = normalize(way);
	vec3 dx = dFdx(middle);
	vec3 dy = dFdy(middle);

	// four places in the cell, no two of them side by side
	float sum = 0.0;
	float sunny = 0.0;
	for (int i = 0; i < 4; i++) {
		vec3 off = i == 0 ? vec3(-0.125, -0.375, -0.375) : i == 1 ? vec3(0.375, -0.125, 0.125)
				: i == 2 ? vec3(-0.375, 0.125, -0.125) : vec3(0.125, 0.375, 0.375);
		vec3 p = middle + dx * off.x + dy * off.y + way * (thick * off.z);
		float d = ember_fogThickness(p);
		sum += d;
		sunny += d > 0.0 && u_emberFogSunShadow > 0.5 ? d * ember_fogSun(p) : d;
	}
	if (sum <= 0.0) {
		out_FragColor = vec4(0.0);
		return;
	}
	float hidden = 1.0 - exp(-sum * 0.25 * length_ * ember_fogLumps(middle));
	sunny = mix(1.0, sunny / sum, u_emberFogSunShadow * u_emberSunSize.z);

	v_position = middle;
	vec3 light = u_emberFogAmbient;
	for (int i = 0; i < 4; i++) {
		vec4 sun = u_emberFogSunWay[i];
		if (sun.w > 0.0) {
			light += u_emberFogSunColor[i] * (ember_fogPhase(u_emberFogDrift.w, dot(ray, sun.xyz))
					* (i == 0 ? sunny * ember_cloudShadow() : 1.0));
		}
	}
	uvec2 list = ember_lampList();
	for (uint i = 0u; i < list.y; i++) {
		uint entry = list.x + i;
		uint at = entry >> 2u;
		uint four = texelFetch(u_emberLampLists, ivec2(int(at & 1023u), int(at >> 10u) + 4), 0).r;
		int lamp = int(four >> ((entry & 3u) * 8u) & 255u);
		vec4 place = texelFetch(u_emberLampData, ivec2(0, lamp), 0);
		vec3 d = place.xyz - middle;
		float dist2 = max(dot(d, d), 1e-8);
		float far = dist2 / (place.w * place.w);
		if (far >= 1.0) {
			continue;
		}
		far *= far;
		float end = 1.0 - far * far;
		vec3 l = d * inversesqrt(dist2);
		vec4 cone = texelFetch(u_emberLampData, ivec2(2, lamp), 0);
		float a = clamp(cone.w - dot(l, cone.xyz), 0.0, 1.0);
		float part = end * end * a * a * texelFetch(u_emberLampData, ivec2(3, lamp), 0).x;
		if (part <= 0.0) {
			continue;
		}
		// the mean of 1 / (1 + distance²) on the cell's line, so that a small glow does not fall between two cells
		float along = dot(d, ray);
		float wide = sqrt(1.0 + max(dist2 - along * along, 0.0));
		part *= (atan((length_ * 0.5 - along) / wide) + atan((length_ * 0.5 + along) / wide)) / (wide * length_);
		vec4 color = texelFetch(u_emberLampData, ivec2(1, lamp), 0);
		if (color.w >= 0.0) {
			part *= ember_lampShadow(int(color.w + 0.5), -d, vec3(0.0), vec3(0.0));
		}
		light += color.rgb * (part * ember_fogPhase(u_emberFogDrift.w * 0.5, dot(ray, l)));
	}
	out_FragColor = vec4(light * u_emberFogTint * hidden, hidden);
}
