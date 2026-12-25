// Ember3D shader chunk "ember/sky.vert" (F3-072): the sky's triangle over the whole picture, at the far end of the
// depth range. Gives the fragment stage the direction of each pixel, not normalised.

attribute vec2 a_position;
uniform vec3 u_emberSkyRight;     // camera axes; the first two reach to the picture's edge at distance 1
uniform vec3 u_emberSkyUp;
uniform vec3 u_emberSkyForward;
varying vec3 v_direction;
#ifdef EMBER_SKY_FOG
varying vec2 v_screen;
#endif

void main()
{
	v_direction = u_emberSkyForward + u_emberSkyRight * a_position.x + u_emberSkyUp * a_position.y;
#ifdef EMBER_SKY_FOG
	v_screen = a_position * 0.5 + 0.5;
#endif
	gl_Position = vec4(a_position, 1.0, 1.0);
}
