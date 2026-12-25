// Ember3D "ember/occlusion_show.frag" (F3-157): the occlusion alone, for the editor's look "Occlusion".
uniform sampler2D u_emberAoFound;

void main()
{
	out_FragColor = vec4(vec3(texelFetch(u_emberAoFound, ivec2(gl_FragCoord.xy), 0).r), 1.0);
}
