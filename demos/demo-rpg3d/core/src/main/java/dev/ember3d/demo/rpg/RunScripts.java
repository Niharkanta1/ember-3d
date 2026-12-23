package dev.ember3d.demo.rpg;

/** What the scripted runs play: the main quest, part by part. */
final class RunScripts {

    private RunScripts() {
    }

    /** Both quests asked for, the herbs picked, armed, and at the gate of the crypt. */
    static void village(Pilot p) {
        Story story = p.place.story;
        p.talk("miller", 0);
        p.talk("innkeeper", 0);
        p.use("moonwort-1").use("moonwort-3").use("moonwort-4");
        p.talk("innkeeper", 0);
        p.talk("smith", 0);
        p.once("buy", () -> {
            story.smith.buy("sword");
            story.gear.equip(p.place.player, "sword");
        });
        p.walk("crypt");
    }

    /** Three people in turn; only the smith has something to choose. */
    static void talks(Pilot p) {
        p.talk("smith", 0).talk("guard").talk("baker");
    }

    /** The key, the chests, the Warden and the lantern, and back up. */
    static void crypt(Pilot p) {
        p.use("chest").use("chest-2");
        p.once("dress", () -> {
            for (String each : new String[] {"cap", "coat", "helmet"}) {
                p.place.story.gear.equip(p.place.player, each);
            }
        });
        p.use("key").use("door").use("lantern").walk("player");
    }
}
