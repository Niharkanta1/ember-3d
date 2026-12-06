// Ember3D shader chunk "ember/post.vert" (F3-014): the full-screen triangle of post effects. Gives the fragment
// stage v_uv, 0-1 from the bottom left of the window.

attribute vec2 a_position;
varying vec2 v_uv;

void main()
{
	v_uv = a_position * 0.5 + 0.5;
	gl_Position = vec4(a_position, 0.0, 1.0);
}
