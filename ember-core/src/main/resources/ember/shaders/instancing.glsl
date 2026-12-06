// Ember3D shader chunk "ember/instancing.glsl" (F3-018): GPU instancing, vertex stage. Under instancedFlag (set for
// instanced draws of shaders with the feature "instanced") each instance's world matrix arrives as four attributes,
// (one mat4 attribute, a_i_world: libGDX fills its four columns as locations base to base + 3), and EMBER_MODEL_MATRIX is that matrix times the model part's own node matrix (u_worldTrans); otherwise it is
// u_worldTrans. ember_instanceNormal turns a normal by the instance's rotation (right for uniform scale).
uniform mat4 u_worldTrans;

#ifdef instancedFlag
attribute mat4 a_i_world;

mat4 ember_instanceMatrix()
{
	return a_i_world;
}

#define EMBER_MODEL_MATRIX (ember_instanceMatrix() * u_worldTrans)

vec3 ember_instanceNormal(vec3 n)
{
	return mat3(a_i_world) * n;
}
#else
#define EMBER_MODEL_MATRIX u_worldTrans

vec3 ember_instanceNormal(vec3 n)
{
	return n;
}
#endif
