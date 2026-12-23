// Ember3D shader chunk "ember/skinning.glsl" (F3-011): skeletal skinning, vertex stage. Defines skinningFlag when the
// mesh has bone weights and the variant has bones.
// Vendored from gdx-gltf 2.3.0 (pbr.vs.glsl, split into chunks), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
// Changes: baked poses (F3-143), ember/poses.glsl.
#include "ember/poses.glsl"
#ifdef boneWeight0Flag
#define boneWeightsFlag
attribute vec2 a_boneWeight0;
#endif
#ifdef boneWeight1Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight1;
#endif
#ifdef boneWeight2Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight2;
#endif
#ifdef boneWeight3Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight3;
#endif
#ifdef boneWeight4Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight4;
#endif
#ifdef boneWeight5Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight5;
#endif
#ifdef boneWeight6Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight6;
#endif
#ifdef boneWeight7Flag
#ifndef boneWeightsFlag
#define boneWeightsFlag
#endif
attribute vec2 a_boneWeight7;
#endif

#if defined(numBones) && defined(boneWeightsFlag)
#if (numBones > 0)
#define skinningFlag
#endif
#endif

#ifdef emberBakedFlag
#ifndef skinningFlag
#define skinningFlag
#endif
#define EMBER_INFLUENCE(w) ember_weighted(w)
#elif defined(numBones)
#if numBones > 0
uniform mat4 u_bones[numBones];
#define EMBER_INFLUENCE(w) ((w).y * u_bones[int((w).x)])
#endif
#endif

// The vertex's skinning matrix; the identity without skinning.
mat4 ember_skinning()
{
#if defined(emberBakedFlag) && !defined(boneWeightsFlag)
	return ember_bone(0.0);   // a part that hangs on one node
#elif defined(skinningFlag)
	mat4 skinning = mat4(0.0);
	#ifdef boneWeight0Flag
	skinning += EMBER_INFLUENCE(a_boneWeight0);
	#endif
	#ifdef boneWeight1Flag
	skinning += EMBER_INFLUENCE(a_boneWeight1);
	#endif
	#ifdef boneWeight2Flag
	skinning += EMBER_INFLUENCE(a_boneWeight2);
	#endif
	#ifdef boneWeight3Flag
	skinning += EMBER_INFLUENCE(a_boneWeight3);
	#endif
	#ifdef boneWeight4Flag
	skinning += EMBER_INFLUENCE(a_boneWeight4);
	#endif
	#ifdef boneWeight5Flag
	skinning += EMBER_INFLUENCE(a_boneWeight5);
	#endif
	#ifdef boneWeight6Flag
	skinning += EMBER_INFLUENCE(a_boneWeight6);
	#endif
	#ifdef boneWeight7Flag
	skinning += EMBER_INFLUENCE(a_boneWeight7);
	#endif
	return skinning;
#else
	return mat4(1.0);
#endif
}
