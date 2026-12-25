// Ember3D shader chunk "ember/occlusion_view.glsl" (F3-157), fragment stage: from depths to places before the camera,
// in metres: x to the right, y up, z towards the viewer. Internal to OcclusionDraw.java.
uniform vec4 u_emberAoLens;      // half the picture's width and height at a distance of 1; two numbers of the depths
uniform float u_emberAoFlat;     // 1 when all lines of sight are parallel
uniform vec2 u_emberAoSize;      // of the whole picture, in pixels

const float EMBER_NOTHING = 1e6;    // the distance of a pixel where nothing solid is

// How far away along the view direction a value of the depth picture is.
float ember_away(float depth)
{
	if (depth >= 1.0) {
		return EMBER_NOTHING;
	}
	float z = depth * 2.0 - 1.0;
	return u_emberAoFlat > 0.5 ? (u_emberAoLens.w - z) / u_emberAoLens.z : u_emberAoLens.w / (z + u_emberAoLens.z);
}

// The place seen at a point of the picture, counted in its pixels.
vec3 ember_place(vec2 point, float away)
{
	vec2 p = (point / u_emberAoSize * 2.0 - 1.0) * u_emberAoLens.xy;
	return vec3(u_emberAoFlat > 0.5 ? p : p * away, -away);
}

// Towards the viewer.
vec3 ember_toViewer(vec3 place)
{
	return u_emberAoFlat > 0.5 ? vec3(0.0, 0.0, 1.0) : normalize(-place);
}

uniform sampler2D u_emberAoNormals;
uniform mat3 u_emberAoTurn;      // from the world to the view

// The direction of the surface at a pixel, never away from the viewer.
vec3 ember_facing(ivec2 pixel, vec3 toViewer)
{
	vec4 stored = texelFetch(u_emberAoNormals, pixel, 0);
	if (stored.a < 0.5) {
		return toViewer;   // a mesh without normals
	}
	vec3 n = u_emberAoTurn * (stored.xyz * 2.0 - 1.0);
	if (dot(n, n) < 0.01) {
		return toViewer;   // at an edge it is the mean of several samples, which can cancel out
	}
	n = normalize(n);
	float d = dot(n, toViewer);
	if (d < -0.3) {
		return -n;         // the back of a leaf
	}
	return d < 0.01 ? normalize(n + toViewer * (0.01 - d)) : n;
}
