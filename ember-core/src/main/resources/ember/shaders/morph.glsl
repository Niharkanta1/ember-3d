// Ember3D shader chunk "ember/morph.glsl" (F3-011): glTF morph targets, vertex stage.
// Vendored from gdx-gltf 2.3.0 (pbr.vs.glsl, split into chunks), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
#ifdef position0Flag
attribute vec3 a_position0;
#endif
#ifdef normal0Flag
attribute vec3 a_normal0;
#endif
#ifdef tangent0Flag
attribute vec3 a_tangent0;
#endif
#ifdef position1Flag
attribute vec3 a_position1;
#endif
#ifdef normal1Flag
attribute vec3 a_normal1;
#endif
#ifdef tangent1Flag
attribute vec3 a_tangent1;
#endif
#ifdef position2Flag
attribute vec3 a_position2;
#endif
#ifdef normal2Flag
attribute vec3 a_normal2;
#endif
#ifdef tangent2Flag
attribute vec3 a_tangent2;
#endif
#ifdef position3Flag
attribute vec3 a_position3;
#endif
#ifdef normal3Flag
attribute vec3 a_normal3;
#endif
#ifdef tangent3Flag
attribute vec3 a_tangent3;
#endif
#ifdef position4Flag
attribute vec3 a_position4;
#endif
#ifdef normal4Flag
attribute vec3 a_normal4;
#endif
#ifdef tangent4Flag
attribute vec3 a_tangent4;
#endif
#ifdef position5Flag
attribute vec3 a_position5;
#endif
#ifdef normal5Flag
attribute vec3 a_normal5;
#endif
#ifdef tangent5Flag
attribute vec3 a_tangent5;
#endif
#ifdef position6Flag
attribute vec3 a_position6;
#endif
#ifdef normal6Flag
attribute vec3 a_normal6;
#endif
#ifdef tangent6Flag
attribute vec3 a_tangent6;
#endif
#ifdef position7Flag
attribute vec3 a_position7;
#endif
#ifdef normal7Flag
attribute vec3 a_normal7;
#endif
#ifdef tangent7Flag
attribute vec3 a_tangent7;
#endif

#ifdef position0Flag
#ifndef morphTargetsFlag
#define morphTargetsFlag
#endif
uniform vec4 u_morphTargets1;
#endif

#ifdef position4Flag
uniform vec4 u_morphTargets2;
#endif

// Morphed position, normal and tangent of the vertex (each unchanged without morph targets).
vec3 ember_morphPosition(vec3 v)
{
#ifdef morphTargetsFlag
	#ifdef position0Flag
	v += a_position0 * u_morphTargets1.x;
	#endif
	#ifdef position1Flag
	v += a_position1 * u_morphTargets1.y;
	#endif
	#ifdef position2Flag
	v += a_position2 * u_morphTargets1.z;
	#endif
	#ifdef position3Flag
	v += a_position3 * u_morphTargets1.w;
	#endif
	#ifdef position4Flag
	v += a_position4 * u_morphTargets2.x;
	#endif
	#ifdef position5Flag
	v += a_position5 * u_morphTargets2.y;
	#endif
	#ifdef position6Flag
	v += a_position6 * u_morphTargets2.z;
	#endif
	#ifdef position7Flag
	v += a_position7 * u_morphTargets2.w;
	#endif
#endif
	return v;
}

vec3 ember_morphNormal(vec3 v)
{
#ifdef morphTargetsFlag
	#ifdef normal0Flag
	v += a_normal0 * u_morphTargets1.x;
	#endif
	#ifdef normal1Flag
	v += a_normal1 * u_morphTargets1.y;
	#endif
	#ifdef normal2Flag
	v += a_normal2 * u_morphTargets1.z;
	#endif
	#ifdef normal3Flag
	v += a_normal3 * u_morphTargets1.w;
	#endif
	#ifdef normal4Flag
	v += a_normal4 * u_morphTargets2.x;
	#endif
	#ifdef normal5Flag
	v += a_normal5 * u_morphTargets2.y;
	#endif
	#ifdef normal6Flag
	v += a_normal6 * u_morphTargets2.z;
	#endif
	#ifdef normal7Flag
	v += a_normal7 * u_morphTargets2.w;
	#endif
#endif
	return v;
}

vec3 ember_morphTangent(vec3 v)
{
#ifdef morphTargetsFlag
	#ifdef tangent0Flag
	v += a_tangent0 * u_morphTargets1.x;
	#endif
	#ifdef tangent1Flag
	v += a_tangent1 * u_morphTargets1.y;
	#endif
	#ifdef tangent2Flag
	v += a_tangent2 * u_morphTargets1.z;
	#endif
	#ifdef tangent3Flag
	v += a_tangent3 * u_morphTargets1.w;
	#endif
	#ifdef tangent4Flag
	v += a_tangent4 * u_morphTargets2.x;
	#endif
	#ifdef tangent5Flag
	v += a_tangent5 * u_morphTargets2.y;
	#endif
	#ifdef tangent6Flag
	v += a_tangent6 * u_morphTargets2.z;
	#endif
	#ifdef tangent7Flag
	v += a_tangent7 * u_morphTargets2.w;
	#endif
#endif
	return v;
}
