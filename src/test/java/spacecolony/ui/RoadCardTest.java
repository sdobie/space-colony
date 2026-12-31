package spacecolony.ui;

import java.awt.Component;
import java.awt.Container;
import javax.swing.AbstractButton;
import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.sim.Road;
import spacecolony.sim.World;
import spacecolony.sim.Worlds;
import spacecolony.testutil.Edt;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** The card that says what to do next, and its Launch button (Plan 16 §6.2). */
class RoadCardTest {
    private static AbstractButton launch(Container c) {
        for (Component k : c.getComponents()) if (RoadCard.LAUNCH.equals(k.getName())) return (AbstractButton) k;
        return null;
    }

    @Test void showsTheChapterAndItsSteps() throws Exception {
        Edt.run(() -> {
            Engine e = new Engine(WorldGenerator.generate(5));
            RoadCard card = new RoadCard(e);
            assertTrue(card.refresh());
            String text = PanelSmokeTest.allText(card);
            assertTrue(text.contains("1. Foothold"), text);
            for (Road.Step s : Road.steps(e.world())) assertTrue(text.contains(s.text()), s.text());
            assertNull(launch(card));
            assertFalse(card.refresh(), "nothing changed");
        });
    }

    @Test void launchesOnce_thenGoesAway() throws Exception {
        Edt.run(() -> {
            World w = Worlds.established(5);
            w.chapter = Road.Chapter.REACHING;
            Engine e = new Engine(w);
            RoadCard card = new RoadCard(e);
            card.refresh();
            AbstractButton b = launch(card);
            assertTrue(b.isEnabled());
            b.doClick();
            assertEquals(1, e.queuedCommands().size());
            card.refresh();
            assertFalse(launch(card).isEnabled());
            assertEquals("Counting down…", launch(card).getText());
            e.tick();
            card.refresh();
            assertTrue(Road.spaceOpen(e.world()));
            assertFalse(card.isVisible());
        });
    }
}
