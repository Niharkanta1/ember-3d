// Ember3D shader chunk "ember/screen.glsl" (F3-011): screen position and depth, fragment stage. Uses the built-ins
// u_screenSize and u_cameraNearFar.

// The fragment's position on screen, 0-1 from the bottom left.
vec2 ember_screenUV()
{
	return gl_FragCoord.xy / u_screenSize;
}

// A depth buffer value (0-1) as a distance from the camera along its view direction, in world units.
float ember_linearDepth(float depth)
{
	float n = u_cameraNearFar.x;
	float f = u_cameraNearFar.y;
	float z = depth * 2.0 - 1.0;
	return 2.0 * n * f / (f + n - z * (f - n));
}

// This fragment's distance from the camera along its view direction, in world units.
float ember_fragmentDistance()
{
	return ember_linearDepth(gl_FragCoord.z);
}
