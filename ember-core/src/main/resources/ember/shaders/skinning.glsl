// Ember3D shader chunk "ember/skinning.glsl" (F3-011): skeletal skinning, vertex stage. Defines skinningFlag when the
// mesh has bone weights and the variant has bones.
// Vendored from gdx-gltf 2.3.0 (pbr.vs.glsl, split into chunks), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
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

#if defined(numBones)
#if numBones > 0
uniform mat4 u_bones[numBones];
#endif
#endif

// The vertex's skinning matrix; the identity without skinning.
mat4 ember_skinning()
{
#ifdef skinningFlag
	mat4 skinning = mat4(0.0);
	#ifdef boneWeight0Flag
	skinning += (a_boneWeight0.y) * u_bones[int(a_boneWeight0.x)];
	#endif
	#ifdef boneWeight1Flag
	skinning += (a_boneWeight1.y) * u_bones[int(a_boneWeight1.x)];
	#endif
	#ifdef boneWeight2Flag
	skinning += (a_boneWeight2.y) * u_bones[int(a_boneWeight2.x)];
	#endif
	#ifdef boneWeight3Flag
	skinning += (a_boneWeight3.y) * u_bones[int(a_boneWeight3.x)];
	#endif
	#ifdef boneWeight4Flag
	skinning += (a_boneWeight4.y) * u_bones[int(a_boneWeight4.x)];
	#endif
	#ifdef boneWeight5Flag
	skinning += (a_boneWeight5.y) * u_bones[int(a_boneWeight5.x)];
	#endif
	#ifdef boneWeight6Flag
	skinning += (a_boneWeight6.y) * u_bones[int(a_boneWeight6.x)];
	#endif
	#ifdef boneWeight7Flag
	skinning += (a_boneWeight7.y) * u_bones[int(a_boneWeight7.x)];
	#endif
	return skinning;
#else
	return mat4(1.0);
#endif
}
