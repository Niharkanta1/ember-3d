package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Intent;

/** The states of {@link Brains} for fights from cover and for searching (F3-130). */
final class CoverStates {

    /** It stands at its place within this, metres. */
    private static final float ARRIVES = 0.25f;
    private static final float AT = 0.12f;
    /** Longer than this on its way it fights where it is, seconds. */
    private static final float WALKS = 8f;
    /** Between two looks whether it is hidden. */
    private static final float LOOKS = 0.2f;
    /** Out for so long without seeing the enemy it hides again, and others may shoot. */
    private static final float LOOKS_OUT = 0.8f;
    /** Between two looks for cover, and so often before it fights in the open. */
    private static final float AGAIN = 0.3f;
    private static final int TRIES = 4;
    /** Seen for so long it goes without waiting for its squad's permit. */
    private static final float RUNS = 1.5f;
    private static final float EYE = 1.5f;
    /** It looks around within so many metres of where the enemy was. */
    private static final float SEARCH_RADIUS = 7f;

    private CoverStates() {
    }

    private static <T> T need(World world, int entity, Class<T> type) {
        T c = world.get(entity, type);
        if (c == null) {
            throw new IllegalStateException("Entity " + entity + " \"" + world.name(entity) + "\" has no "
                    + type.getSimpleName() + ", which this state needs");
        }
        return c;
    }

    private static boolean knows(World world, int entity) {
        Senses s = need(world, entity, Senses.class);
        return s.aware && s.target != World.NONE && world.isAlive(s.target);
    }

    /** The eye of the one it fights: where that is, or was when it was seen last. */
    private static void threat(World world, int entity, Vector3 out) {
        Senses s = world.get(entity, Senses.class);
        world.transforms().getWorldPosition(s.target, out);
        if (!s.seeing) {
            out.x = s.lastX;
            out.z = s.lastZ;
        }
        out.y += EYE;
    }

    private static void still(Intent in) {
        in.moveX = 0f;
        in.moveZ = 0f;
        in.faceX = 0f;
        in.faceZ = 0f;
        in.firing = false;
    }

    /** Goes to a place that hides it. */
    static final class Take implements AiState {

        private final CoverPoints cover;
        private final SquadSystem squads;
        private final boolean flank;
        private final String inCover;
        private final String onLost;
        private final Vector3 threat = new Vector3();

        Take(CoverPoints cover, SquadSystem squads, boolean flank, String inCover, String onLost) {
            this.cover = cover;
            this.squads = squads;
            this.flank = flank;
            this.inCover = inCover;
            this.onLost = onLost;
        }

        @Override
        public void enter(int entity, World world) {
            CoverUser u = need(world, entity, CoverUser.class);
            Walker w = need(world, entity, Walker.class);
            u.time = 0f;
            u.nextLook = 0f;
            u.tries = 0;
            u.walks = false;
            u.peeking = false;
            u.wish.not = u.spot.point;
            u.wish.skip = 0;
            u.arrival = w.arrivalDistance;
            w.arrivalDistance = ARRIVES;
            Intent in = need(world, entity, Intent.class);
            in.firing = false;
            in.crouch = false;
        }

        @Override
        public String update(int entity, World world, float delta) {
            if (!knows(world, entity)) {
                return onLost;
            }
            CoverUser u = world.get(entity, CoverUser.class);
            Walker w = world.get(entity, Walker.class);
            u.time += delta;
            if (!u.walks) {
                u.nextLook -= delta;
                if (u.nextLook > 0f || !cover.mayLook()) {
                    return null;
                }
                threat(world, entity, threat);
                u.wish.kind = w.kind;
                u.wish.flank = flank;
                if (!cover.find(entity, threat, u.wish, u.spot)) {
                    u.nextLook = AGAIN;
                    u.wish.skip += u.wish.looks;   // the next ones
                    if (u.wish.not >= 0) {
                        u.wish.not = -1;   // better the old one than none
                        u.wish.skip = 0;
                    }
                    if (++u.tries < TRIES) {
                        return null;
                    }
                    cover.leave(entity);
                    u.spot.point = -1;
                    return inCover;
                }
                u.walks = true;
                u.shotFrom = 0;
                w.goTo(u.spot.place);
                return null;
            }
            if (w.state == Walker.State.ARRIVED) {
                return inCover;
            }
            if (w.state == Walker.State.NO_WAY || u.time > WALKS) {
                cover.leave(entity);
                u.spot.point = -1;
                return inCover;
            }
            return null;
        }

        @Override
        public void exit(int entity, World world) {
            Walker w = world.get(entity, Walker.class);
            w.arrivalDistance = world.get(entity, CoverUser.class).arrival;
            w.stop();
            Squad squad = squads == null ? null : squads.of(entity);
            if (squad != null) {
                squad.doneMoving(entity);
            }
        }
    }

    /** Hides, comes out to shoot, hides. */
    static final class Shoot implements AiState {

        private final CoverPoints cover;
        private final SquadSystem squads;
        private final String takeCover;
        private final String flank;
        private final String onLost;
        private final Vector3 threat = new Vector3();
        private final Vector3 here = new Vector3();
        private final Vector3 aim = new Vector3();

        Shoot(CoverPoints cover, SquadSystem squads, String takeCover, String flank, String onLost) {
            this.cover = cover;
            this.squads = squads;
            this.takeCover = takeCover;
            this.flank = flank;
            this.onLost = onLost;
        }

        @Override
        public void enter(int entity, World world) {
            CoverUser u = need(world, entity, CoverUser.class);
            need(world, entity, Intent.class);
            u.time = u.hideSeconds * 0.6f;
            u.nextLook = 0f;
            u.seen = 0f;
            u.exposed = false;
            u.peeking = false;
        }

        @Override
        public String update(int entity, World world, float delta) {
            Intent in = world.get(entity, Intent.class);
            if (!knows(world, entity)) {
                return onLost;
            }
            CoverUser u = world.get(entity, CoverUser.class);
            Senses s = world.get(entity, Senses.class);
            Squad squad = squads == null ? null : squads.of(entity);
            SquadMember member = world.get(entity, SquadMember.class);
            threat(world, entity, threat);
            world.transforms().getWorldPosition(entity, here);
            boolean open = u.spot.point < 0;
            u.time += delta;
            u.nextLook -= delta;
            if (u.nextLook <= 0f && !open && cover.mayLook()) {
                u.nextLook = LOOKS;
                u.exposed = !cover.hidden(u.spot.point, threat, here.y);
            }
            u.exposed |= open;
            u.seen = u.exposed && s.seeing ? u.seen + delta : 0f;

            String next = change(entity, u, squad, member, open);
            if (next != null) {
                return next;
            }
            float hides = u.hideSeconds * (member != null && member.role == SquadRole.SUPPRESS ? 0.5f : 1f);
            if (!u.peeking && (u.exposed && s.seeing || u.time >= hides)
                    && (squad == null || squad.mayShoot(entity))) {
                u.peeking = true;
                u.sees = false;
                u.time = 0f;
            } else if (u.peeking && (u.time >= u.peekSeconds || !u.sees && u.time >= LOOKS_OUT)) {
                u.peeking = false;
                u.time = 0f;
                u.shotFrom = u.sees ? u.shotFrom + 1 : Math.max(1, u.peeks);   // nothing to shoot at from here
                if (squad != null) {
                    squad.doneShooting(entity);
                }
            }
            in.crouch = !u.peeking && !open && u.spot.kind == CoverKind.LOW;
            stand(in, u.peeking ? u.spot.peek : u.spot.place, open);
            in.faceX = threat.x - here.x;
            in.faceZ = threat.z - here.z;
            in.firing = u.peeking && s.seeing;
            u.sees |= in.firing;
            if (in.firing) {
                aim(entity, world, s, u, in);
            } else if (u.peeking && u.suppressSeconds > 0f && s.sinceSeen < u.suppressSeconds) {
                in.firing = true;   // at where it was, to keep it down
                in.aimX = s.lastX - here.x;
                in.aimZ = s.lastZ - here.z;
                in.aimY = threat.y - EYE + u.aimHeight - here.y - s.eyeHeight;
                u.sees = true;   // that counts as shooting from there
            }
            u.throwWait -= delta;
            if (u.grenadeAfter > 0f && u.grenades > 0 && s.sinceSeen > u.grenadeAfter && u.throwWait <= 0f && !u.wantsThrow
                    && (squad == null || squad.mayThrow(u.grenadeAfter))) {
                u.grenades--;
                u.wantsThrow = true;
                u.throwAt.set(s.lastX, threat.y - EYE, s.lastZ);
                u.throwWait = u.grenadeAfter;
            }
            return null;
        }

        /** The state for another place, or null to stay. */
        private String change(int entity, CoverUser u, Squad squad, SquadMember member, boolean open) {
            boolean late = u.seen >= u.reactSeconds + RUNS;
            boolean wants = u.seen >= u.reactSeconds || !u.peeking && u.peeks > 0 && u.shotFrom >= u.peeks
                    || open && u.time >= u.hideSeconds && !u.peeking;
            if (!wants || !late && squad != null && !squad.mayMove(entity)) {
                return null;
            }
            u.shotFrom = 0;
            return flank != null && member != null && member.role == SquadRole.FLANK && !u.exposed ? flank : takeCover;
        }

        /** Straight to its place or to the side, a step or two. */
        private void stand(Intent in, Vector3 to, boolean open) {
            float dx = to.x - here.x;
            float dz = to.z - here.z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (open || away < AT) {
                in.moveX = 0f;
                in.moveZ = 0f;
                return;
            }
            float part = Math.min(1f, Math.max(0.25f, away / 0.6f));
            in.moveX = dx / away * part;
            in.moveZ = dz / away * part;
        }

        private void aim(int entity, World world, Senses s, CoverUser u, Intent in) {
            world.transforms().getWorldPosition(s.target, aim);
            in.aimX = aim.x - here.x;
            in.aimZ = aim.z - here.z;
            in.aimY = aim.y + u.aimHeight - here.y - s.eyeHeight;
        }

        @Override
        public void exit(int entity, World world) {
            Intent in = world.get(entity, Intent.class);
            still(in);
            in.crouch = false;
            world.get(entity, CoverUser.class).peeking = false;
            Squad squad = squads == null ? null : squads.of(entity);
            if (squad != null) {
                squad.doneShooting(entity);
            }
        }
    }

    /** Goes to where the enemy was last, and looks around there. */
    static final class Search implements AiState {

        private final NavBackend nav;
        private final SquadSystem squads;
        private final float seconds;
        private final String onSight;
        private final String onGiveUp;
        private final RandomXS128 random;
        private final Vector3 to = new Vector3();

        Search(NavBackend nav, SquadSystem squads, float seconds, long seed, String onSight, String onGiveUp) {
            this.nav = nav;
            this.squads = squads;
            this.seconds = seconds;
            this.onSight = onSight;
            this.onGiveUp = onGiveUp;
            random = new RandomXS128(seed);
        }

        @Override
        public void enter(int entity, World world) {
            Walker w = need(world, entity, Walker.class);
            Senses s = need(world, entity, Senses.class);
            Squad squad = squads == null ? null : squads.of(entity);
            world.transforms().getWorldPosition(entity, to);
            if (squad != null && squad.sinceSeen < Float.MAX_VALUE) {
                to.set(squad.lastSeen);
            } else {
                to.x = s.lastX;
                to.z = s.lastZ;
            }
            w.rest = 0f;
            if (nav.nearestWalkable(to, w.kind, to)) {
                w.home.set(to);
                w.goTo(to);
            } else {
                world.transforms().getWorldPosition(entity, w.home);
            }
        }

        @Override
        public String update(int entity, World world, float delta) {
            Senses s = world.get(entity, Senses.class);
            if (s.aware) {
                return onSight;
            }
            Walker w = world.get(entity, Walker.class);
            if (w.active && w.state == Walker.State.WALKING) {
                return null;
            }
            w.rest += delta;   // the way there does not count
            if (w.rest >= seconds) {
                return onGiveUp;
            }
            if (w.rest % 1.5f < delta && nav.randomWalkable(w.home, SEARCH_RADIUS, w.kind, random, to)) {
                w.goTo(to);
            }
            return null;
        }

        @Override
        public void exit(int entity, World world) {
            world.get(entity, Walker.class).stop();
        }
    }
}
