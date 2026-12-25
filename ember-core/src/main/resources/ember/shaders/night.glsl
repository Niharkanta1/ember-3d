// Ember3D shader chunk "ember/night.glsl" (F3-166), fragment stage: moon, stars and clouds in the sky (sky.frag).

#ifdef EMBER_SKY_MOON
uniform vec3 u_emberToMoon;
uniform vec3 u_emberMoonColor;
uniform vec4 u_emberMoonShape;     // half its width in radians, phase, the disc's brightness, the glow's
uniform mat3 u_emberStarTurn;
uniform float u_emberStars;

float ember_starChance(vec3 p)
{
	p = fract(p * vec3(0.1031, 0.1030, 0.0973));
	p += dot(p, p.yxz + 33.33);
	return fract((p.x + p.y) * p.z);
}

// Each square on the sides of a cube around the world has at most one star, well inside it.
float ember_stars(vec3 dir, float pixel)
{
	dir = u_emberStarTurn * dir;
	vec3 a = abs(dir);
	float side = a.x > a.y && a.x > a.z ? (dir.x > 0.0 ? 0.0 : 1.0) : a.y > a.z ? (dir.y > 0.0 ? 2.0 : 3.0)
			: dir.z > 0.0 ? 4.0 : 5.0;
	vec2 at = side < 2.0 ? dir.yz / a.x : side < 4.0 ? dir.xz / a.y : dir.xy / a.z;
	at *= 48.0;
	vec3 square = vec3(floor(at) + 64.0, side * 7.0 + 1.0);
	float chance = ember_starChance(square);
	if (chance > 0.22) {
		return 0.0;
	}
	vec2 middle = 0.25 + 0.5 * vec2(ember_starChance(square + 131.0), ember_starChance(square + 257.0));
	float size = ember_starChance(square + 389.0);
	size *= size * size * size;
	// a star is a point: it keeps its light when a pixel is larger than its disc
	float radius = 0.0007 + 0.0008 * size;
	float seen = max(radius, pixel * 0.7);
	float away = length(fract(at) - middle) / 48.0;
	return (0.15 + 1.6 * size) * (1.0 - smoothstep(seen * 0.4, seen * 1.4, away)) * radius * radius / (seen * seen)
			* 1.5;
}

vec3 ember_moonGlow(vec3 dir)
{
	float near = max(dot(dir, u_emberToMoon), 0.0);
	near *= near;
	near *= near;
	float wide = near * near * near;
	float tight = pow(near, 50.0);
	return u_emberMoonColor * u_emberMoonShape.w * (wide * 0.35 + tight);
}

// The light of the disc, and in alpha how much of the sky it hides.
vec4 ember_moonDisc(vec3 dir, float pixel)
{
	vec3 side = normalize(cross(vec3(0.0, 1.0, 0.001), u_emberToMoon));
	vec2 at = vec2(dot(dir, side), dot(dir, cross(u_emberToMoon, side))) / u_emberMoonShape.x;
	float r = length(at);
	float edge = max(pixel / u_emberMoonShape.x, 1e-4);
	float inside = (1.0 - smoothstep(1.0 - edge, 1.0 + edge, r)) * step(0.0, dot(dir, u_emberToMoon));
	if (inside <= 0.0) {
		return vec4(0.0);
	}
	float lit = 2.0 * u_emberMoonShape.y - 1.0;     // how far the sun stands behind the viewer
	vec3 n = vec3(at, sqrt(max(1.0 - r * r, 0.0)));
	float day = smoothstep(-0.12, 0.2, dot(n, vec3(sqrt(max(1.0 - lit * lit, 0.0)), 0.0, lit)));
	day = u_emberMoonShape.y >= 0.999 ? 1.0 : day;
#ifdef EMBER_SKY_CLOUDS
	float spots = texture(u_emberClouds, at * 0.09 + 0.31).g;
#else
	float spots = 0.5 + 0.25 * sin(at.x * 5.0 + sin(at.y * 4.0) * 1.7) * cos(at.y * 6.0 + at.x * 2.0);
#endif
	return vec4(u_emberMoonColor * u_emberMoonShape.z * day * (0.7 + 0.45 * spots), inside);
}
#endif

#ifdef EMBER_SKY_CLOUDS
uniform vec3 u_emberSkyEye;
uniform vec3 u_emberCloudLight;    // what a thin cloud looks like
uniform vec4 u_emberCloudHigh;     // the higher layer: as u_emberCloudMap, and its share; w the clouds' height

// The clouds' light, and in alpha how much of the sky they hide.
vec4 ember_skyClouds(vec3 dir, vec3 glow)
{
	if (dir.y <= 0.0) {
		return vec4(0.0);
	}
	vec2 way = dir.xz / (dir.y + 0.1) * u_emberCloudHigh.w;
	float deep = ember_cloudDepth(u_emberSkyEye.xz + way);
	float low = smoothstep(0.0, 0.3, deep);
	float body = smoothstep(-0.05, 0.75, deep);        // grows on towards the middle, so that no edge is drawn round it
	float edge = 1.0 - u_emberCloudMap.w * 0.9;
	float high = smoothstep(edge, edge + 0.6, texture(u_emberClouds, way * u_emberCloudHigh.x + u_emberCloudHigh.yz).g);
	float all = 1.0 - (1.0 - low * 0.9) * (1.0 - high * 0.6);
	vec3 light = u_emberCloudLight * (1.2 - 0.65 * body) + glow * (1.25 - 1.0 * body);
	return vec4(light, all * smoothstep(0.0, 0.22, dir.y));
}
#endif
