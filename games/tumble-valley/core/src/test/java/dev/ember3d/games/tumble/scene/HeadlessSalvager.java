package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.games.tumble.enemy.HeadlessFight;
import dev.ember3d.games.tumble.item.TumbleItems;
import dev.ember3d.games.tumble.player.Upgrades;
import dev.ember3d.games.tumble.weapon.Arsenal;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.games.tumble.world.HeadlessValley;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.physics.PhysicsConfig;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.List;

/**
 * F3-093's tests: a {@link HeadlessFight} in a valley whose detours hold the game's items, with the salvager's kit:
 * items, drops, the arsenal, stats, the shield and what cleared areas leave. Things said to the player are kept in
 * {@link #said}.
 */
final class HeadlessSalvager implements AutoCloseable {

    final HeadlessFight f;
    final WorldFlags flags;
    final TumbleItems items;
    final SalvagerKit kit;
    final List<String> said = new ArrayList<>();
    private final Vector3 gun = new Vector3();
    private final Vector3 aim = new Vector3();

    HeadlessSalvager(long seed) throws Exception {
        this(new HeadlessValley(), seed, null);
    }

    /** @param flags a loaded save's world flags, or null for a new game */
    HeadlessSalvager(HeadlessValley h, long seed, WorldFlags flags) throws Exception {
        this.flags = flags != null ? flags : new WorldFlags(h.events);
        items = TumbleItems.read(h.assets);
        f = new HeadlessFight(h, seed, this.flags, items.roller());
        if (flags == null) {
            f.valley.state().begin(seed);
        }
        DefaultInput input = new DefaultInput(h.time, h.events);
        input.setBindings(InputBindings.parse(h.assets.get("input", JsonValue.class), "input"));
        kit = new SalvagerKit(h.world, h.events, input, h.prefabs, items, TumbleWeapons.read(h.assets),
                Upgrades.parse(h.assets.get("world.upgrades", JsonValue.class), "world.upgrades"), f.combat,
                f.valley, this.flags, -new PhysicsConfig().gravity.y, seed, said::add);
        kit.setPlayer(f.player);
        f.step();
    }

    Arsenal arsenal() {
        return kit.arsenal();
    }

    /** The salvager pulls the trigger towards (x, y, z) this frame, from the shoulder. */
    void fireAt(float x, float y, float z) {
        Vector3 p = f.h.world.get(f.player, Transform.class).position;
        gun.set(p.x, p.y + 1.2f, p.z);
        aim.set(x, y, z);
        kit.arsenal().fire(f.player, gun, aim);
    }

    void fireAt(Vector3 point) {
        fireAt(point.x, point.y, point.z);
    }

    @Override
    public void close() {
        kit.dispose();
        f.close();
    }
}
