// Ember3D shader chunk "ember/poses.glsl" (F3-143), vertex stage: what each copy of an instanced model has besides its
// place, and baked poses. a_i_unit is the row of the pose, with the way to the next row as its fraction, and the tint.
// Under emberBakedFlag a bone's matrix comes from the picture u_emberPoses: a row for each pose, three texels a bone.
#ifdef instancedFlag
attribute vec4 a_i_unit;
#endif

#ifdef emberBakedFlag
uniform HIGH sampler2D u_emberPoses;
uniform int u_emberPoseFirst;   // the part's first bone

mat4 ember_bone(float index)
{
	int x = (u_emberPoseFirst + int(index)) * 3;
	int row = int(a_i_unit.x);
	float share = a_i_unit.x - float(row);
	vec4 a = texelFetch(u_emberPoses, ivec2(x, row), 0);
	vec4 b = texelFetch(u_emberPoses, ivec2(x + 1, row), 0);
	vec4 c = texelFetch(u_emberPoses, ivec2(x + 2, row), 0);
	if (share > 0.001) {
		a = mix(a, texelFetch(u_emberPoses, ivec2(x, row + 1), 0), share);
		b = mix(b, texelFetch(u_emberPoses, ivec2(x + 1, row + 1), 0), share);
		c = mix(c, texelFetch(u_emberPoses, ivec2(x + 2, row + 1), 0), share);
	}
	return transpose(mat4(a, b, c, vec4(0.0, 0.0, 0.0, 1.0)));
}

// One influence: the bone's number and its weight.
mat4 ember_weighted(vec2 influence)
{
	if (influence.y <= 0.0) {
		return mat4(0.0);
	}
	return influence.y * ember_bone(influence.x);
}
#endif
