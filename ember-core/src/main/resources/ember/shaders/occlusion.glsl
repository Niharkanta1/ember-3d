// Ember3D shader chunk "ember/occlusion.glsl" (F3-157), fragment stage: what corners, folds and gaps take of the light
// from all around, and the contact shadows of the first directional light. Both come from one picture of the whole view
// (OcclusionDraw.java). ember/lights.glsl includes it.

#if defined(emberCornersFlag) && defined(colorFlag) && !defined(occlusionTextureFlag)
#define EMBER_CORNERS v_color.a   // what the importer baked into the model (F3-167)
#else
#define EMBER_CORNERS 1.0
#endif

#ifdef emberOcclusionFlag
uniform sampler2D u_emberOcclusionMap;
uniform vec2 u_emberOcclusion;     // whether the material takes the one and the other

// How much light from all around reaches this pixel, 0 to 1.
float ember_open()
{
	return min(EMBER_CORNERS, mix(1.0, texelFetch(u_emberOcclusionMap, ivec2(gl_FragCoord.xy), 0).r,
			u_emberOcclusion.x));
}

// 0 where something close by hides the first directional light.
float ember_contact()
{
	return mix(1.0, texelFetch(u_emberOcclusionMap, ivec2(gl_FragCoord.xy), 0).g, u_emberOcclusion.y);
}

// How much of a reflection is left where "open" of the surroundings are seen: a mirror loses less than a matt surface.
float ember_openReflection(float open, float NdotV, float alphaRoughness)
{
	return clamp(pow(NdotV + open, exp2(-16.0 * alphaRoughness - 1.0)) - 1.0 + open, 0.0, 1.0);
}
#else
float ember_open()
{
	return EMBER_CORNERS;
}
#endif
