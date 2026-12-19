// Ember3D standard vertex shader "ember/standard.vert" (F3-011): morph targets, skinning, normals and tangents,
// texture coordinates, vertex colours and the shadow map. Custom shaders can use it as their vertex file; it writes
// v_position (world), v_normal or v_TBN, v_texCoord0, v_texCoord1 and v_color for the fragment stage, and
// v_localPosition (model space) when EMBER_LOCAL_POSITION is defined before it.
// Vendored from gdx-gltf 2.3.0 (pbr.vs.glsl), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
#include "ember/transform.glsl"
#include "ember/shadows.glsl"
#include "ember/instancing.glsl"

varying vec3 v_position;

#ifdef emberWindowSplitFlag
// the see-through window draws the part twice and compares the depths (F3-081)
invariant gl_Position;
#endif

#ifdef EMBER_LOCAL_POSITION
// the position in the model's own space, before skinning (ember.dissolve, F3-016)
varying vec3 v_localPosition;
#endif

#if defined(colorFlag)
varying vec4 v_color;
attribute vec4 a_color;
#endif

#ifdef normalFlag
#ifdef tangentFlag
varying mat3 v_TBN;
#else
varying vec3 v_normal;
#endif
#endif

#ifdef textureFlag
attribute vec2 a_texCoord0;
varying vec2 v_texCoord0;
uniform mat3 u_texCoord0Transform;
#endif

#ifdef textureCoord1Flag
attribute vec2 a_texCoord1;
varying vec2 v_texCoord1;
uniform mat3 u_texCoord1Transform;
#endif

void main()
{
#ifdef textureFlag
	v_texCoord0 = (u_texCoord0Transform * vec3(a_texCoord0, 1.0)).xy;
#endif
#ifdef textureCoord1Flag
	v_texCoord1 = (u_texCoord1Transform * vec3(a_texCoord1, 1.0)).xy;
#endif
#if defined(colorFlag)
	v_color = a_color;
#endif

#ifdef EMBER_LOCAL_POSITION
	v_localPosition = a_position;
#endif

	mat4 skin = ember_skinning();
	vec4 pos = ember_worldPosition(skin);
	v_position = vec3(pos.xyz) / pos.w;
	gl_Position = u_projViewTrans * pos;
	ember_shadowVertex(pos);

#ifdef normalFlag
	vec3 normalW = ember_worldNormal(skin);
#ifdef tangentFlag
	vec3 tangentW = normalize(vec3(EMBER_MODEL_MATRIX * vec4(ember_skinnedTangent(skin), 0.0)));
	vec3 bitangentW = cross(normalW, tangentW) * a_tangent.w;
	v_TBN = mat3(tangentW, bitangentW, normalW);
#else
	v_normal = normalW;
#endif
#endif
}
