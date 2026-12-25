// Ember3D shader chunk "ember/transform.glsl" (F3-011): model, view and projection, vertex stage; instancing
// (F3-018) through ember/instancing.glsl. Includes morph
// targets and skinning: ember_worldPosition(skin) and ember_worldNormal(skin) are the vertex after both.
// Vendored from gdx-gltf 2.3.0 (pbr.vs.glsl, split into chunks), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
#include "ember/morph.glsl"
#include "ember/skinning.glsl"
#include "ember/instancing.glsl"

attribute vec3 a_position;
uniform mat4 u_projViewTrans;

#ifdef normalFlag
attribute vec3 a_normal;
uniform mat3 u_normalMatrix;
#endif

#ifdef tangentFlag
attribute vec4 a_tangent;
#endif

#if defined(emberTintFlag) && defined(instancedFlag)
varying vec3 v_emberTint;
#endif
#if defined(emberFadeFlag) && defined(instancedFlag)
varying float v_emberFade;   // F3-159; it comes in fours with the tint's red
#endif

// World position of the vertex; skin is ember_skinning(). Call it: it also hands the copy's tint on (F3-143).
vec4 ember_worldPosition(mat4 skin)
{
#if defined(emberTintFlag) && defined(instancedFlag)
#ifdef emberFadeFlag
	v_emberTint = pow(vec3(mod(a_i_unit.y, 4.0), a_i_unit.zw), vec3(2.2));
#else
	v_emberTint = pow(a_i_unit.yzw, vec3(2.2));
#endif
#endif
#if defined(emberFadeFlag) && defined(instancedFlag)
	v_emberFade = floor(a_i_unit.y * 0.25) / 63.0 - 1.0;
#endif
#ifdef skinningFlag
	return EMBER_MODEL_MATRIX * skin * vec4(ember_morphPosition(a_position), 1.0);
#else
	return EMBER_MODEL_MATRIX * vec4(ember_morphPosition(a_position), 1.0);
#endif
}

#ifdef normalFlag
// The normal after morphing and skinning, in model space.
vec3 ember_skinnedNormal(mat4 skin)
{
#ifdef skinningFlag
	return (skin * vec4(ember_morphNormal(a_normal), 0.0)).xyz;
#else
	return ember_morphNormal(a_normal);
#endif
}

// The normal in world space, normalised.
vec3 ember_worldNormal(mat4 skin)
{
	return normalize(ember_instanceNormal(u_normalMatrix * ember_skinnedNormal(skin)));
}
#endif

#ifdef tangentFlag
// The tangent after morphing and skinning, in model space.
vec3 ember_skinnedTangent(mat4 skin)
{
#ifdef skinningFlag
	return (skin * vec4(ember_morphTangent(a_tangent.xyz), 0.0)).xyz;
#else
	return ember_morphTangent(a_tangent.xyz);
#endif
}
#endif
