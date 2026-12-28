package dev.ember3d.kit.quests;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.save.WorldFlags;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A hundred open quests of three objectives cost next to nothing (F3-134, criterion 5). */
class QuestAllocationTest {

    @Test
    @Tag("timing")
    void aHundredOpenQuestsAreCheap() {
        StringBuilder text = new StringBuilder("{ \"version\": 1, \"quests\": [");
        for (int i = 0; i < 100; i++) {
            text.append(i == 0 ? "" : ",").append("{ \"id\": \"q").append(i)
                    .append("\", \"stages\": [ { \"id\": \"s\", ")
                    .append("\"objectives\": [ { \"id\": \"a\", \"have\": \"item:x\", \"need\": 1000 }, ")
                    .append("{ \"id\": \"b\", \"flag\": \"f").append(i).append("\" }, ")
                    .append("{ \"id\": \"c\", \"flag\": \"g\", \"is\": \"open\" } ] } ] }");
        }
        World world = new World(false);
        DefaultEventBus events = new DefaultEventBus(false);
        QuestLog log = new QuestLog(world, QuestBook.parse(new JsonReader().parse(text + "] }"), "many"),
                new WorldFlags(events), events).source("item", name -> 7);
        world.addSystem(log);
        for (int i = 0; i < 100; i++) {
            log.start("q" + i);
        }
        TimeState time = new TimeState(1f / 60f);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        long nanos = Long.MAX_VALUE;
        for (int i = 0; i < 4_000; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            long begun = System.nanoTime();
            world.runPhase(Phase.FIXED, time);
            log.tell("rat", 1);
            long took = System.nanoTime() - begun;
            if (i >= 3_000) {
                allocated += threads.getThreadAllocatedBytes(id) - before;
                nanos = Math.min(nanos, took);
            }
        }
        System.out.println("100 open quests: " + nanos / 1e6 + " ms a step at best");
        assertThat(allocated).as("bytes in 1000 steps").isLessThan(1_000L);
        assertThat(nanos).as("ns a step").isLessThan(100_000L);
    }
}
