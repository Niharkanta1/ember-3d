// Ember3D shader chunk "ember/sky.frag" (F3-072): draws the sky with the sun's disc and glow, and the gamma correction
// of every other material (ember/output.glsl).
#include "ember/sky.glsl"
#ifdef EMBER_SKY_CLOUDS
#include "ember/clouds.glsl"
#endif
#if defined(EMBER_SKY_MOON) || defined(EMBER_SKY_CLOUDS)
#include "ember/night.glsl"
#endif
#ifdef emberToneFlag
#include "ember/tone_curves.glsl"
#endif
#ifdef EMBER_SKY_FOG
uniform HIGH sampler3D u_emberFogCells;   // F3-166: all of it lies before the sky
uniform vec4 u_emberFogDepth;
varying vec2 v_screen;
#endif

varying vec3 v_direction;

#ifdef EMBER_SKY_PLAIN
uniform vec4 u_emberSkyClear;            // the colour behind a scene that has no sky

void main()
{
	vec4 fog = u_emberFogDepth.w > 0.5 ? textureLod(u_emberFogCells, vec3(v_screen, 1.0), 0.0) : vec4(0.0, 0.0, 0.0, 1.0);
	vec3 c = pow(u_emberSkyClear.rgb, vec3(GAMMA_CORRECTION)) * fog.a + fog.rgb;
	out_FragColor = vec4(pow(c, vec3(1.0 / GAMMA_CORRECTION)), 1.0 - (1.0 - u_emberSkyClear.a) * fog.a);
}
#else
void main()
{
	vec3 dir = normalize(v_direction);
	vec3 c = ember_skyBehindSun(dir);
	if (u_emberSunShape.y > 0.0) {
		c += ember_sunGlow(dir);
	}
#ifdef EMBER_SKY_MOON
	float pixel = length(fwidth(dir)) * 0.7;
	vec3 moonGlow = ember_moonGlow(dir);
	c += moonGlow;
	vec4 moon = ember_moonDisc(dir, pixel);
	moon *= smoothstep(-0.004, 0.004, dir.y);
	c += vec3(0.85, 0.92, 1.0) * (u_emberStars * ember_stars(dir, pixel) * smoothstep(0.02, 0.3, dir.y)
			* (1.0 - moon.a));
	c += moon.rgb * moon.a;
#endif
	// the disc; the distance between two directions is close to their angle, and exact enough where a cosine is not
	float away = length(dir - u_emberToSun);
	float edge = max(fwidth(away), 1e-5);
	float disc = u_emberSunShape.x > 0.0 ? 1.0 - smoothstep(u_emberSunShape.x - edge, u_emberSunShape.x + edge, away)
			: 0.0;
	disc *= smoothstep(-0.004, 0.004, dir.y);   // sets behind the horizon
	c += u_emberSunColor * disc;   // on top of the glow, so it is never darker than the sky around it
#ifdef EMBER_SKY_CLOUDS
	vec3 through = u_emberSunShape.y > 0.0 ? ember_sunGlow(dir) : vec3(0.0);
#ifdef EMBER_SKY_MOON
	through += moonGlow;
#endif
	vec4 clouds = ember_skyClouds(dir, through);
	c = mix(c, clouds.rgb, clouds.a);
#endif
#ifdef EMBER_SKY_FOG
	if (u_emberFogDepth.w > 0.5) {
		vec4 fog = textureLod(u_emberFogCells, vec3(v_screen, 1.0), 0.0);
		c = max(c, vec3(0.0)) * fog.a + fog.rgb;
	}
#endif
	out_FragColor = vec4(pow(max(c, vec3(0.0)), vec3(1.0 / GAMMA_CORRECTION)), 1.0);
#ifdef emberToneFlag
	out_FragColor.rgb = ember_toneHere(out_FragColor.rgb);
#endif
}
#endif
