package spacecolony.sim;

import org.junit.jupiter.api.Test;
import spacecolony.sim.phases.TransitPhase;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 13 §2.1: haulers and tankers burn half; colonizers and explorers burn what they always did. */
class FreightFuelTest {
    private final World w = WorldGenerator.generate(1L);

    /** The trip formula before Plan 13. */
    private double standard(ShipClass c, double cargo, long t0, long t1) {
        double[] a = OrbitalGeometry.bodyPosition(w, "earth", t0), b = OrbitalGeometry.bodyPosition(w, "mars", t1);
        return 0.5 * (c.dryMass() + cargo) * Math.hypot(b[0] - a[0], b[1] - a[1]);
    }

    @Test void freightBurnsHalf_othersTheSame() {
        for (ShipClass c : ShipClass.values()) {
            double factor = c == ShipClass.HAULER || c == ShipClass.TANKER ? 0.5 : 1.0;
            assertEquals(factor, c.fuelFactor(), c.name());
            for (double cargo : new double[] {0, 100})
                assertEquals(factor * standard(c, cargo, 10, 40),
                    TransitPhase.fuelCostBodies(w, c, cargo, "earth", "mars", 10, 40), 1e-9, c.name());
        }
    }

    @Test void estimateUsesTheSameFactor() {
        long arrive = TransitPhase.estimateArrival(w, ShipClass.TANKER, "earth", "mars", 5);
        assertEquals(0.5 * standard(ShipClass.TANKER, 50, 5, arrive),
            TransitPhase.estimateFuelBodies(w, ShipClass.TANKER, 50, "earth", "mars", 5), 1e-9);
    }
}
