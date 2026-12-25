// Ember3D shader chunk "ember/fog.glsl" (F3-011): distance fog and low fog, fragment stage.
// Vendored from gdx-gltf 2.3.0 (pbr.fs.glsl, the fog part), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
// Changes: low fog and fog in the sky's colour (F3-073); without their defines it compiles to what it was.
#include "ember/env.glsl"

// How fog lies over a colour; both as on the screen. On bright targets (F3-153) light is mixed, not screen colours.
vec3 ember_fogMix(vec3 color, vec3 fog, float share)
{
#ifdef EMBER_HDR
	return pow(mix(pow(max(color, vec3(0.0)), vec3(2.2)), pow(max(fog, vec3(0.0)), vec3(2.2)), share), vec3(1.0 / 2.2));
#else
	return mix(color, fog, share);
#endif
}

#ifdef emberFogSkyFlag
#include "ember/sky.glsl"
uniform float u_emberFogSky;   // how much of the sky's colour the distance fog has

// The sky behind v_position as it looks on the screen, with the sun's glow and without its disc.
vec3 ember_skyBehind()
{
	vec3 dir = normalize(v_position - u_cameraPosition.xyz);
	vec3 c = max(ember_skyBehindSun(dir) + ember_sunGlow(dir), vec3(0.0));
#ifdef GAMMA_CORRECTION
	c = pow(c, vec3(1.0 / GAMMA_CORRECTION));
#endif
#ifdef EMBER_HDR
	return c;
#else
	return min(c, vec3(1.0));
#endif
}
#endif

#ifdef emberLowFogFlag
uniform vec3 u_emberFogLow;        // lower edge, 1 / thickness, what a metre of full fog takes away
uniform vec4 u_emberFogLowColor;   // alpha: how much of the sky's colour replaces it

// The fog's thickness added up from its lower edge to the height h, where 1 is the upper edge.
float ember_lowFogSum(float h)
{
	float inside = clamp(h, 0.0, 1.0);
	return min(h, 0.0) + inside - 0.5 * inside * inside;
}

// The part that low fog hides between the camera and v_position (ExtrasAttribute.lowFog is the same in Java).
float ember_lowFog()
{
	float a = (u_cameraPosition.y - u_emberFogLow.x) * u_emberFogLow.y;
	float b = (v_position.y - u_emberFogLow.x) * u_emberFogLow.y;
	float mean = abs(b - a) < 0.001 ? clamp(1.0 - (a + b) * 0.5, 0.0, 1.0)
			: (ember_lowFogSum(b) - ember_lowFogSum(a)) / (b - a);
	return 1.0 - exp(-u_emberFogLow.z * mean * length(u_cameraPosition.xyz - v_position));
}
#endif

#ifdef emberLitFogFlag
uniform HIGH sampler3D u_emberFogCells;   // light, and what is left of what is behind it (F3-166, lit_fog.frag)
uniform mat4 u_emberFogView;              // to across, up, way and divisor
uniform vec4 u_emberFogDepth;             // where the cells begin, 1 / how deep they are, slabs, 0 for none
uniform float u_emberFogAdds;             // 0 for what is only added to the picture: the fog there is drawn already

// Fog that sun, moon and lamps shine into, over a colour as it looks on the screen.
vec3 ember_litFog(vec3 color)
{
	if (u_emberFogDepth.w < 0.5) {
		return color;
	}
	vec4 p = u_emberFogView * vec4(v_position, 1.0);
	// one slab less than there is up to here: none of it can lie behind this surface, where another light may shine
	float slab = max(sqrt(clamp((p.z - u_emberFogDepth.x) * u_emberFogDepth.y, 0.0, 1.0)) * u_emberFogDepth.z - 1.0, 0.0);
	vec4 fog = textureLod(u_emberFogCells, vec3(p.xy / p.w * 0.5 + 0.5, (slab + 0.5) / (u_emberFogDepth.z + 1.0)), 0.0);
	return pow(pow(max(color, vec3(0.0)), vec3(2.2)) * fog.a + fog.rgb * u_emberFogAdds, vec3(1.0 / 2.2));
}
#define EMBER_LIT_FOG(c) ember_litFog(c)
#else
#define EMBER_LIT_FOG(c) (c)
#endif

// The colour with the environment's fog applied at v_position; unchanged when the scene has no fog.
vec3 ember_applyFog(vec3 color)
{
#ifdef emberFogSkyFlag
	vec3 sky = ember_skyBehind();
#endif
#ifdef emberLowFogFlag
	vec3 low = u_emberFogLowColor.rgb;
#ifdef emberFogSkyFlag
	low = mix(low, sky, u_emberFogLowColor.a);
#endif
	color = ember_fogMix(color, low, ember_lowFog());
#endif
#ifdef fogFlag
	float eyeDistance = length(u_cameraPosition.xyz - v_position);
#ifdef fogEquationFlag
	float fog = (eyeDistance - u_fogEquation.x) / (u_fogEquation.y - u_fogEquation.x);
	fog = clamp(fog, 0.0, 1.0);
	fog = pow(fog, u_fogEquation.z);
#else
	float fog = min(1.0, eyeDistance * eyeDistance * u_cameraPosition.w);
#endif
#ifdef emberFogSkyFlag
	return EMBER_LIT_FOG(ember_fogMix(color, mix(u_fogColor.rgb, sky, u_emberFogSky), fog * u_fogColor.a));
#else
	return EMBER_LIT_FOG(ember_fogMix(color, u_fogColor.rgb, fog * u_fogColor.a));
#endif
#else
	return EMBER_LIT_FOG(color);
#endif
}
