// Ember3D shader chunk "ember/lamps.glsl" (F3-156), fragment stage: the point and spot lights of the semirealistic
// tier. The view is cut into 16 x 9 x 24 blocks, and each has a list of the lamps that reach it (LightBlocks.java,
// LampLists.java). ember/lights.glsl includes it. A shader loops over them like this:
//
//   uvec2 list = ember_lampList();
//   for (uint i = 0u; i < list.y; i++) { vec3 l; vec3 light = ember_lamp(list.x + i, dx, dy, l); ... }

uniform HIGH usampler2D u_emberLampLists;   // four rows of blocks, then the lists, four lamps in each number
uniform HIGH sampler2D u_emberLampData;     // a row for each lamp: place, range; colour, shadow; cone; fog
uniform mat4 u_emberLampView;               // to across, up, way and divisor
uniform float u_emberLampSlices;

#ifdef EMBER_FEW_LAMPS   // LOW_POLY (F3-167): no texture is read in the loop, but for the cones of spot lights
uniform vec4 u_emberLampPlace[EMBER_FEW_LAMPS];   // and the range, below 0 for a spot light
uniform vec4 u_emberLampColor[EMBER_FEW_LAMPS];   // and its shadow's place
uint ember_lampsLeft;                             // a bit for each lamp of this block that the loop has not had yet
#endif

#if defined(emberShadowMapsFlag) && EMBER_LAMP_MAPS == 1
float ember_oneShadow;   // the one lamp's shadow here, looked up before the loop: inside it phones take far longer
#endif

// Where the list of this point starts, and how long it is.
uvec2 ember_lampList()
{
#if defined(emberShadowMapsFlag) && EMBER_LAMP_MAPS == 1
	ember_oneShadow = ember_lampShadow(0, vec3(0.0), dFdx(v_position), dFdy(v_position));
#endif
	vec4 p = u_emberLampView * vec4(v_position, 1.0);
	ivec2 tile = ivec2(clamp((p.xy / p.w * 0.5 + 0.5) * vec2(16.0, 9.0), vec2(0.0), vec2(15.5, 8.5)));
	int slice = clamp(int(log(max(p.z, 0.001)) * u_emberLampSlices), 0, 23);
	int block = (slice * 9 + tile.y) * 16 + tile.x;
	uint list = texelFetch(u_emberLampLists, ivec2(block & 1023, block >> 10), 0).r;
#ifdef EMBER_FEW_LAMPS
	ember_lampsLeft = list;
	list -= list >> 1u & 0x55555555u;   // counts the bits
	list = (list & 0x33333333u) + (list >> 2u & 0x33333333u);
	return uvec2(0u, ((list + (list >> 4u) & 0x0f0f0f0fu) * 0x01010101u) >> 24u);
#else
	return uvec2(list & 0x3ffffu, list >> 18u);
#endif
}

// The light of a lamp of the list that reaches this point, its shadow included, and the way "l" to the lamp. dx and dy
// are dFdx and dFdy of v_position, taken before the loop: inside it they are undefined.
vec3 ember_lamp(uint entry, vec3 dx, vec3 dy, out vec3 l)
{
#ifdef EMBER_FEW_LAMPS
	uint lowest = ember_lampsLeft & (~ember_lampsLeft + 1u);
	ember_lampsLeft ^= lowest;
	int lamp = int(floatBitsToUint(float(lowest)) >> 23u) - 127;
	vec4 place = u_emberLampPlace[lamp];
#else
	uint at = entry >> 2u;
	uint four = texelFetch(u_emberLampLists, ivec2(int(at & 1023u), int(at >> 10u) + 4), 0).r;
	int lamp = int(four >> ((entry & 3u) * 8u) & 255u);
	vec4 place = texelFetch(u_emberLampData, ivec2(0, lamp), 0);
#endif
	vec3 d = place.xyz - v_position;
	float dist2 = max(dot(d, d), 1e-8);
	l = d * inversesqrt(dist2);
	float far = dist2 / (place.w * place.w);
	if (far >= 1.0) {
		return vec3(0.0);
	}
	// as before for most of its range, then softly to nothing, so that no block has light that its neighbour lacks
	far *= far;
	float end = 1.0 - far * far;
	float a = 1.0;
#ifdef EMBER_FEW_LAMPS
	vec4 color = u_emberLampColor[lamp];
	if (place.w < 0.0)
#endif
	{
		vec4 cone = texelFetch(u_emberLampData, ivec2(2, lamp), 0);
		a = clamp(cone.w - dot(l, cone.xyz), 0.0, 1.0);   // 1 for a point light
	}
	float part = end * end * a * a / (1.0 + dist2);
	if (part <= 0.0) {
		return vec3(0.0);
	}
#ifndef EMBER_FEW_LAMPS
	vec4 color = texelFetch(u_emberLampData, ivec2(1, lamp), 0);
#endif
#ifdef emberShadowMapsFlag
	if (color.w >= 0.0) {
#if EMBER_LAMP_MAPS == 1
		part *= ember_oneShadow;
#else
		part *= ember_lampShadow(int(color.w + 0.5), -d, dx, dy);
#endif
	}
#endif
	return color.rgb * part;
}

// The light of all lamps on a matt surface with the normal n, not yet divided by pi.
vec3 ember_lampLight(vec3 n)
{
	vec3 dx = dFdx(v_position);
	vec3 dy = dFdy(v_position);
	vec3 light = vec3(0.0);
	uvec2 list = ember_lampList();
	for (uint i = 0u; i < list.y; i++) {
		vec3 l;
		vec3 lamp = ember_lamp(list.x + i, dx, dy, l);
		light += lamp * EMBER_DIFFUSE_TERM(clamp(dot(n, l), 0.0, 1.0));
	}
	return light;
}
