// Ember3D shader chunk "ember/surroundings.glsl" (F3-154): light and reflections from the sky or from reflection probes,
// fragment stage. A model has up to two of them, A and B, whose weights add up to 1. Each is a cube whose levels 0 to
// EMBER_ROUGHEST are blurred for roughness 0 to 1; EMBER_SOFT_LEVEL has the light that falls on a matt surface.

#ifdef emberSurroundingsFlag
#ifdef emberSmallSkyFlag   // LOW_POLY (F3-167): only the sky, in a small cube
#define EMBER_ROUGHEST 3.0
#define EMBER_SOFT_LEVEL 4.0
#else
#define EMBER_ROUGHEST 5.0
#define EMBER_SOFT_LEVEL 6.0
#endif

uniform samplerCube u_emberCubeA;
uniform vec4 u_emberShareA;      // weight; times the light; times the reflections; how much of the ambient colours
#ifndef emberSmallSkyFlag
uniform samplerCube u_emberCubeB;
uniform vec4 u_emberShareB;
uniform mat4 u_emberBoxA;        // from the world into a box from -1 to 1
uniform mat4 u_emberBoxB;
uniform vec4 u_emberMiddleA;     // where its picture was taken; w is 1 for a box, 0 for the sky, which is far away
uniform vec4 u_emberMiddleB;
#endif

#ifndef emberSmallSkyFlag
// Where the ray from v_position hits the box, seen from its middle: so a wall's reflection stays at the wall.
vec3 ember_inBox(vec3 dir, mat4 box, vec4 middle)
{
	if (middle.w == 0.0) {
		return dir;
	}
	vec3 p = (box * vec4(v_position, 1.0)).xyz;
	vec3 d = mat3(box) * dir;
	d = mix(d, vec3(1e-6), lessThan(abs(d), vec3(1e-6)));
	vec3 far = (sign(d) - p) / d;
	return v_position + dir * max(min(far.x, min(far.y, far.z)), 0.0) - middle.xyz;
}
#endif

vec3 ember_soft(samplerCube cube, vec4 share, vec3 n)
{
	return share.x * (textureLod(cube, n, EMBER_SOFT_LEVEL).rgb * share.y + EMBER_AMBIENT(n) * share.w);
}

#ifndef emberSmallSkyFlag
vec3 ember_sharp(samplerCube cube, vec4 share, mat4 box, vec4 middle, vec3 dir, float roughness)
{
	// a rough surface gathers from all around, for which the box is no better than the direction itself
	vec3 at = mix(normalize(ember_inBox(dir, box, middle)), dir, roughness * roughness);
	return share.x * (textureLod(cube, at, roughness * EMBER_ROUGHEST).rgb * share.z + EMBER_AMBIENT(dir) * share.w);
}
#endif

// The light from all around on a matt surface with the world normal n.
vec3 ember_softLight(vec3 n)
{
	vec3 light = ember_soft(u_emberCubeA, u_emberShareA, n);
#ifndef emberSmallSkyFlag
	if (u_emberShareB.x > 0.0) {
		light += ember_soft(u_emberCubeB, u_emberShareB, n);
	}
#endif
	return light;
}

// What a surface with the world normal n and a roughness from 0 to 1 reflects; dir is the mirror's direction.
vec3 ember_reflected(vec3 n, vec3 dir, float roughness)
{
	// a rough surface sees mostly what is nearer its normal
	float r2 = roughness * roughness;
	dir = normalize(mix(dir, n, r2 * r2));
#ifdef emberSmallSkyFlag
	return textureLod(u_emberCubeA, dir, roughness * EMBER_ROUGHEST).rgb * u_emberShareA.z
			+ EMBER_AMBIENT(dir) * u_emberShareA.w;
#else
	vec3 light = ember_sharp(u_emberCubeA, u_emberShareA, u_emberBoxA, u_emberMiddleA, dir, roughness);
	if (u_emberShareB.x > 0.0) {
		light += ember_sharp(u_emberCubeB, u_emberShareB, u_emberBoxB, u_emberMiddleB, dir, roughness);
	}
	return light;
#endif
}

// How much of light from everywhere is reflected: x times the colour that a surface reflects straight on, plus y.
// Fitted to the integral of GGX with height-correlated shadowing, 0.006 off on the mean and 0.06 at most.
vec2 ember_reflectance(float roughness, float NdotV)
{
	float t = 1.0 - NdotV;
	float t2 = t * t;
	float t5 = t2 * t2 * t;
	vec4 across = vec4(1.0, t2, t5, t5 * t2 * t2);
	float r2 = roughness * roughness;
	vec4 rough = vec4(1.0, r2, r2 * roughness, r2 * r2);
	const mat4 X = mat4(0.9898, 0.1129, -1.3225, 0.2303, 1.0351, -6.0861, 7.4929, 7.9528,
			-3.8311, 12.4466, -5.8726, -21.4757, 2.1283, -5.8929, -0.7596, 13.8369);
	const mat4 Y = mat4(0.0022, -0.0502, 1.2871, -0.3184, -0.0655, 2.0137, -10.5187, -0.946,
			0.1388, -4.1234, 16.2161, 4.9011, -0.076, 2.181, -6.9573, -3.6939);
	return clamp(vec2(dot(X * rough, across), dot(Y * rough, across)), vec2(0.05, 0.0), vec2(1.0));
}
#endif
