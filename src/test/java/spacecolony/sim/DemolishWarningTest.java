package spacecolony.sim;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 14 §4: what the demolish dialog warns about. */
class DemolishWarningTest {
    private final Site s = new Site("x", "X", "mars", 0, 0, 100);

    DemolishWarningTest() {
        s.stockpile.put(Resource.METAL, 500.0);
        s.stockpile.put(Resource.COMPONENTS, 500.0);
    }

    private Building add(BuildingType t) { return s.addBuilding(new Building(t, 1)); }
    private List<String> warn(Building b) { return Construction.demolishWarnings(s, b); }

    @Test void theLastOfEachVitalBuilding() {
        assertEquals(List.of("This is your only working mine. All this colony's ore and ice come from it."), warn(add(BuildingType.MINE)));
        assertEquals(List.of("This is your only source of COMPONENTS."), warn(add(BuildingType.FACTORY)));
        assertEquals(List.of("This is your only working farm."), warn(add(BuildingType.FARM)));
        assertEquals(List.of("This is your only working power plant. Mines, farms and refineries stop without it."),
            warn(add(BuildingType.POWER_PLANT)));
        for (BuildingType t : List.of(BuildingType.HABITAT, BuildingType.SPACEPORT, BuildingType.RESEARCH_LAB,
                BuildingType.FUEL_PLANT, BuildingType.ELECTROLYZER))
            assertEquals(List.of(), warn(add(t)), t.name());
    }

    @Test void refineryAndFurnaceStandInForEachOther_forMetalOnly() {
        Building refinery = add(BuildingType.REFINERY);
        assertEquals(List.of("This is your only source of METAL.", "This is your only source of WATER."), warn(refinery));
        Building furnace = add(BuildingType.FURNACE);
        assertEquals(List.of("This is your only source of WATER."), warn(refinery));
        assertEquals(List.of(), warn(furnace));
        s.buildings.remove(refinery);
        assertEquals(List.of("This is your only source of METAL."), warn(furnace));
    }

    @Test void onlyAWorkingSpareCounts() {
        Building mine = add(BuildingType.MINE);
        Building spare = add(BuildingType.MINE);
        assertEquals(List.of(), warn(mine));
        spare.enabled = false;
        assertEquals(1, warn(mine).size());
        assertEquals(List.of(), warn(spare), "a damaged building isn't doing the job");
        spare.enabled = true;
        spare.level = 0;
        spare.daysLeft = 3;
        assertEquals(1, warn(mine).size());
    }

    @Test void saysWhenAnotherIsOutOfReach_countingTheRefund() {
        Building mine = add(BuildingType.MINE); // costs 20 METAL, 5 COMPONENTS; refunds 10 and 2
        s.stockpile.put(Resource.METAL, 2.0);
        s.stockpile.put(Resource.COMPONENTS, 3.0);
        assertEquals("You couldn't afford to build another: it needs 20 METAL, and you'd have 12.", warn(mine).get(1));
        s.stockpile.put(Resource.METAL, 10.0);
        assertEquals(1, warn(mine).size());
        s.stockpile.put(Resource.METAL, 0.0);
        s.stockpile.put(Resource.COMPONENTS, 0.0);
        assertEquals("You couldn't afford to build another: it needs 20 METAL, and you'd have 10; it needs 5 COMPONENTS, and you'd have 2.",
            warn(mine).get(1));
    }
}
