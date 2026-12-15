package dev.ember3d.games.shooter;

import dev.ember3d.save.SaveData;

/** What the player did in a world (F3-050), for the victory screen; kept in the slot. */
final class RunTotals {

    /** Fights won: rooms cleared of enemies. */
    int fights;
    int kills;
    int deaths;
    /** Scrap picked up, spent or lost included. */
    int scrap;
    boolean victoryShown;

    void save(SaveData into) {
        into.set("f", fights).set("k", kills).set("d", deaths).set("s", scrap).set("v", victoryShown);
    }

    void load(SaveData from) {
        fights = Math.max(0, from.getInt("f", 0));
        kills = Math.max(0, from.getInt("k", 0));
        deaths = Math.max(0, from.getInt("d", 0));
        scrap = Math.max(0, from.getInt("s", 0));
        victoryShown = from.getBool("v", false);
    }
}
