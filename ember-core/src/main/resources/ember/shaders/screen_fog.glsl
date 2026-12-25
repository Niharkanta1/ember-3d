// Ember3D shader chunk "ember/screen_fog.glsl" (F3-167): how much fog lies along a way, for ember/screen_fog.frag and
// ember/fog_over.glsl.

uniform HIGH mat4 u_emberFogInverse;
uniform HIGH vec3 u_emberFogEye;
uniform HIGH vec4 u_emberFogBody;         // thickness, 1.0986 / height, top, distance

// The thickness added up from the ground to a height, for 1 of it at the ground.
HIGH float ember_fogBelow(HIGH float y)
{
	return y <= 0.0 ? y : (1.0 - exp(-u_emberFogBody.y * y)) / u_emberFogBody.y;
}

// The same along a way of this length from one height to another.
HIGH float ember_fogAlong(HIGH float from, HIGH float to, HIGH float length_)
{
	HIGH float rise = to - from;
	if (abs(rise) < 0.01) {
		return from < u_emberFogBody.z ? length_ * exp(-u_emberFogBody.y * max(from, 0.0)) : 0.0;
	}
	return length_ * (ember_fogBelow(min(to, u_emberFogBody.z)) - ember_fogBelow(min(from, u_emberFogBody.z))) / rise;
}

// From the eye to what the depth shows: the direction, and how far as fog goes at most.
HIGH vec4 ember_fogWay(vec2 uv, HIGH float depth)
{
	HIGH vec4 p = u_emberFogInverse * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
	HIGH vec3 way = p.xyz / p.w - u_emberFogEye;
	HIGH float far = length(way);
	return vec4(way / max(far, 1e-6), min(far, u_emberFogBody.w));
}

// How much the fog along it hides, 0 to 1.
float ember_fogHidden(HIGH vec4 way)
{
	return 1.0 - exp(-u_emberFogBody.x * ember_fogAlong(u_emberFogEye.y, u_emberFogEye.y + way.y * way.w, way.w));
}
