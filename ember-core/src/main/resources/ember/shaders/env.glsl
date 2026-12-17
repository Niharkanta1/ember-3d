// Ember3D shader chunk "ember/env.glsl" (F3-011).
// Vendored from gdx-gltf 2.3.0 (net/mgsx/gltf/shaders/pbr/env.glsl), Copyright mgsx-dev, Apache License 2.0;
// see NOTICE in this folder. Changes: ambient light from above and below (F3-072).

#ifdef fogFlag
uniform vec4 u_fogColor;

#ifdef fogEquationFlag
uniform vec3 u_fogEquation;
#endif

#endif // fogFlag


#ifdef ambientLightFlag
uniform vec3 u_ambientLight;
// EMBER_AMBIENT(n): the ambient light on a face with the normal n. With ambientBelowFlag the ground has a colour of its
// own, and u_ambientBelow is how much faces that look down get more than those that look up. Without it this is the
// source that was here before, so that the pictures are the same to the last pixel.
#ifdef ambientBelowFlag
uniform vec3 u_ambientBelow;
#define EMBER_AMBIENT(n) (u_ambientLight + u_ambientBelow * (0.5 - 0.5 * (n).y))
#else
#define EMBER_AMBIENT(n) u_ambientLight
#endif
#endif // ambientLightFlag


uniform vec4 u_cameraPosition;

uniform mat4 u_worldTrans;

varying vec3 v_position;


#ifdef transmissionSourceFlag
uniform sampler2D u_transmissionSourceSampler;
uniform float u_transmissionSourceMipmapScale;
#endif

uniform mat4 u_projViewTrans;

uniform vec4 u_clippingPlane;

void applyClippingPlane(){
#ifdef clippingPlaneFlag
	if(dot(v_position - u_clippingPlane.xyz * u_clippingPlane.w, u_clippingPlane.xyz) < 0.0){
		discard;
	}
#endif
}
