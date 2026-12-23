// The unit's pose from the texture: three texels a bone, one row a frame (spike S3-05).
// bones: b0 + 64 b1, b2 + 64 b3; weights in 1/255: floor and fraction of the two last numbers.
mat3x4 ember_poseRows(int bone, int row, float share)
{
	mat3x4 a = mat3x4(texelFetch(u_poses, ivec2(bone * 3, row), 0), texelFetch(u_poses, ivec2(bone * 3 + 1, row), 0),
			texelFetch(u_poses, ivec2(bone * 3 + 2, row), 0));
	if (u_smoothly > 0.5) {
		mat3x4 b = mat3x4(texelFetch(u_poses, ivec2(bone * 3, row + 1), 0),
				texelFetch(u_poses, ivec2(bone * 3 + 1, row + 1), 0),
				texelFetch(u_poses, ivec2(bone * 3 + 2, row + 1), 0));
		a = a * (1.0 - share) + b * share;
	}
	return a;
}

mat3x4 ember_pose(vec4 bones, int row, float share)
{
	ivec4 bone = ivec4(int(bones.x) % 64, int(bones.x) / 64, int(bones.y) % 64, int(bones.y) / 64);
	vec4 w = vec4(floor(bones.z), fract(bones.z) * 256.0, floor(bones.w), fract(bones.w) * 256.0) / 255.0;
	mat3x4 m = ember_poseRows(bone.x, row, share) * w.x;
	if (w.y > 0.002) m += ember_poseRows(bone.y, row, share) * w.y;
	if (w.z > 0.002) m += ember_poseRows(bone.z, row, share) * w.z;
	if (w.w > 0.002) m += ember_poseRows(bone.w, row, share) * w.w;
	return m;
}
