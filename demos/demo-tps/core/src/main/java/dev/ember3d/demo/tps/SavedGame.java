package dev.ember3d.demo.tps;

import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.save.SaveCodec;
import dev.ember3d.save.SaveData;

/** What a saved point keeps: where the player goes on, and what they carry. */
record SavedGame(int point, int[] loaded, int[] reserve, int grenades, int gun) {

    static final String KEY = "dock";

    static SavedGame of(int point, Gun[] guns, int gun, int grenades) {
        int[] loaded = new int[guns.length];
        int[] reserve = new int[guns.length];
        for (int i = 0; i < guns.length; i++) {
            loaded[i] = guns[i].ammo.loaded;
            reserve[i] = guns[i].ammo.reserve;
        }
        return new SavedGame(point, loaded, reserve, grenades, gun);
    }

    void giveTo(Gun[] guns) {
        for (int i = 0; i < guns.length && i < loaded.length; i++) {
            guns[i].ammo.loaded = loaded[i];
            guns[i].ammo.reserve = reserve[i];
        }
    }

    static final SaveCodec<SavedGame> CODEC = new SaveCodec<>() {
        @Override
        public void write(SavedGame g, SaveData out) {
            out.set("point", g.point).set("grenades", g.grenades).set("gun", g.gun).set("guns", g.loaded.length);
            for (int i = 0; i < g.loaded.length; i++) {
                out.set("loaded" + i, g.loaded[i]).set("reserve" + i, g.reserve[i]);
            }
        }

        @Override
        public SavedGame read(SaveData in) {
            int guns = Math.max(0, Math.min(8, in.getInt("guns", 0)));
            int[] loaded = new int[guns];
            int[] reserve = new int[guns];
            for (int i = 0; i < guns; i++) {
                loaded[i] = in.getInt("loaded" + i, 0);
                reserve[i] = in.getInt("reserve" + i, 0);
            }
            return new SavedGame(Math.max(1, Math.min(3, in.getInt("point", 1))), loaded, reserve,
                    in.getInt("grenades", 0), in.getInt("gun", 0));
        }
    };
}
