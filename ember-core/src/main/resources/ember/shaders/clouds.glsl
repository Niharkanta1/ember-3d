// Ember3D shader chunk "ember/clouds.glsl" (F3-166), fragment stage: where clouds are. The sky and the clouds' shadows
// on the ground ask the same function, so a shadow lies where its cloud is.

uniform sampler2D u_emberClouds;   // red, green: noise that goes on at its edges, all values equally often
uniform vec4 u_emberCloudMap;      // 1 / metres of the picture, how far it has drifted, how much is covered

// How far inside the clouds a place is: 0 at their edge.
float ember_cloudDepth(vec2 place)
{
	vec2 at = place * u_emberCloudMap.x + u_emberCloudMap.yz;
#ifdef EMBER_CLOUDS_COARSE
	return textureLod(u_emberClouds, at, 2.0).r - 1.0 + u_emberCloudMap.w * 1.1;
#else
	return texture(u_emberClouds, at).r - 1.0 + u_emberCloudMap.w * 1.1;
#endif
}

// How much light the clouds over a place take, 0 to 1.
float ember_cloudAt(vec2 place)
{
	return smoothstep(0.0, 0.3, ember_cloudDepth(place));
}

#ifdef emberCloudShadowFlag
uniform vec4 u_emberCloudShade;    // metres to the side for each metre up to the light, the clouds' height, strength

// What clouds leave of the first directional light at v_position.
float ember_cloudShadow()
{
	return 1.0 - u_emberCloudShade.w * ember_cloudAt(v_position.xz + u_emberCloudShade.xy * (u_emberCloudShade.z
			- v_position.y));
}
#endif
