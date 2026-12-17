// Ember3D shader chunk "ember/sky.glsl" (F3-072): the colour of the sky in a direction, fragment stage. Colours are
// linear. EMBER_SKY_PICTURES (0 to 3) is the number of pictures that are mixed in.

uniform vec3 u_emberSkyTop;
uniform vec3 u_emberSkyHorizon;
uniform vec3 u_emberSkyGround;
uniform vec3 u_emberToSun;
uniform vec3 u_emberSunColor;
uniform vec2 u_emberSunShape;   // half the disc's width in radians, the glow's strength

#if EMBER_SKY_PICTURES > 0
uniform sampler2D u_emberSkyPicture0;
uniform vec2 u_emberSkyPicture0Shape;   // u straight towards +Z, weight
#endif
#if EMBER_SKY_PICTURES > 1
uniform sampler2D u_emberSkyPicture1;
uniform vec2 u_emberSkyPicture1Shape;
#endif
#if EMBER_SKY_PICTURES > 2
uniform sampler2D u_emberSkyPicture2;
uniform vec2 u_emberSkyPicture2Shape;
#endif

// The gradient. It is a sum of the three colours, so pictures can take their part out of it (SkyUniforms).
vec3 ember_skyGradient(vec3 dir)
{
	float above = 1.0 - clamp(dir.y, 0.0, 1.0);
	float below = 1.0 - clamp(-dir.y * 4.0, 0.0, 1.0);
	vec3 c = mix(u_emberSkyTop, u_emberSkyHorizon, above * above);
	return mix(u_emberSkyGround, c, below * below);
}

#if EMBER_SKY_PICTURES > 0
vec3 ember_skyPicture(sampler2D picture, vec2 shape, vec2 uv)
{
	// level 0: where the two ends of the picture meet the uv jumps, and a smaller level would show as a line
	return pow(textureLod(picture, vec2(uv.x + shape.x, uv.y), 0.0).rgb, vec3(2.2)) * shape.y;
}
#endif

// The sky without the sun. dir has length 1.
vec3 ember_skyBehindSun(vec3 dir)
{
	vec3 c = ember_skyGradient(dir);
#if EMBER_SKY_PICTURES > 0
	vec2 uv = vec2(-atan(dir.x, dir.z) / 6.28318531, 0.5 - asin(clamp(dir.y, -1.0, 1.0)) / 3.14159265);
	c += ember_skyPicture(u_emberSkyPicture0, u_emberSkyPicture0Shape, uv);
#endif
#if EMBER_SKY_PICTURES > 1
	c += ember_skyPicture(u_emberSkyPicture1, u_emberSkyPicture1Shape, uv);
#endif
#if EMBER_SKY_PICTURES > 2
	c += ember_skyPicture(u_emberSkyPicture2, u_emberSkyPicture2Shape, uv);
#endif
	return c;
}

// The glow around the sun.
vec3 ember_sunGlow(vec3 dir)
{
	float near = max(dot(dir, u_emberToSun), 0.0);
	float wide = near * near * near * near;
	wide *= wide;
	float tight = wide * wide * wide * wide;
	tight *= tight;
	return u_emberSunColor * (u_emberSunShape.y * (wide * 0.25 + tight * 0.6));
}
