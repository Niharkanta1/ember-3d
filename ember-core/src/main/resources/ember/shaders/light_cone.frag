// Ember3D internal shader ember.light_cone, fragment stage (F3-074): light seen in the air (LightCone). For each pixel
// it finds where the line of sight, as far as the scene behind leaves it free, comes nearest to the cone's middle, seen
// from its point. That changes smoothly everywhere, so neither the cone's sides nor a wall through it make an edge.
// coneShape: length, tangent of the half-angle, strength, softness.
#include "ember/output.glsl"
#include "ember/scene_depth.glsl"

void main()
{
	vec3 ray = v_position - u_cameraPosition.xyz;
	float here = length(ray);
	ray /= here;
	vec3 from = u_cameraPosition.xyz - u_conePoint;

	// the part of the line between the cone's point and its end, in front of the camera and of what stands behind
	float wall = here * ember_sceneDistanceBehind() / max(ember_fragmentDistance(), 1e-4);
	float a = dot(ray, u_coneAxis);
	float b = dot(from, u_coneAxis);
	float slope = abs(a) < 1e-4 ? (a < 0.0 ? -1e-4 : 1e-4) : a;
	float t0 = -b / slope;
	float t1 = (u_coneShape.x - b) / slope;
	float near = max(min(t0, t1), 0.0);
	float far = min(max(t0, t1), wall);
	if (far <= near)
		discard;

	// the place with the smallest angle to the axis; with the line's other half only the end can be it
	float c = dot(from, ray);
	float under = b - a * c;
	float t = (a * dot(from, from) - b * c) / (abs(under) < 1e-5 ? 1e-5 : under);
	if (b + t * a < 0.0)
		t = a > 0.0 ? far : near;
	t = clamp(t, near, far);
	vec3 p = from + ray * t;
	float along = max(dot(p, u_coneAxis), 1e-4);
	float aside = length(p - u_coneAxis * along) / (along * u_coneShape.y);

	float side = clamp((1.0 - aside) / max(u_coneShape.w, 0.02), 0.0, 1.0);
	side *= side * (3.0 - 2.0 * side);
	float end = 1.0 - clamp(along / u_coneShape.x, 0.0, 1.0);
	float close = clamp((t - u_cameraNearFar.x) * 2.0, 0.0, 1.0);
	float bright = u_coneShape.z * side * end * close;
	ember_writeColor(u_coneColor.rgb, vec4(u_coneColor.rgb, bright));
}
