package spacecolony.ui.colony;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Footprint;
import spacecolony.voxel.Mesh;
import spacecolony.voxel.VoxelModel;
import static org.junit.jupiter.api.Assertions.*;

class BuildingModelsTest {
    @ParameterizedTest @EnumSource(BuildingType.class)
    void fillsItsFootprintAndNoMore_atEveryLevelAndTurn(BuildingType t) {
        for (int level = 1; level <= 5; level++) for (int turn = 0; turn < 4; turn++) {
            Footprint f = Footprint.of(t, turn);
            VoxelModel v = BuildingModels.get(t, level, turn, false, Style.EARTH);
            assertEquals(f.w() * VoxelModel.PER_TILE, v.w);
            assertEquals(f.d() * VoxelModel.PER_TILE, v.d);
            for (int x = 0; x < v.w; x++) for (int z = 0; z < v.d; z++) assertTrue(t == BuildingType.WATER_PUMP || v.solid(x, 0, z), "bare ground at " + x + "," + z);
            assertTrue(v.top() >= 8, "too flat to see");
        }
    }

    @ParameterizedTest @EnumSource(BuildingType.class)
    void everyLevelLooksDifferent_andIsNoSmaller(BuildingType t) {
        Set<Integer> faces = new HashSet<>();
        int solid = 0;
        if (t == BuildingType.LANDING_PAD) return; // comes with a colony and stays as it is
        for (int level = 1; level <= 5; level++) {
            VoxelModel v = BuildingModels.of(t, level);
            assertTrue(faces.add(v.mesh().faces()), t + " level " + level);
            assertTrue(v.top() >= solid, "shrank at level " + level);
            solid = v.top();
        }
    }

    @ParameterizedTest @EnumSource(BuildingType.class)
    void aDamagedOneLooksDamaged(BuildingType t) {
        Mesh whole = BuildingModels.get(t, 2, 0, false, Style.EARTH).mesh(), hit = BuildingModels.get(t, 2, 0, true, Style.EARTH).mesh();
        assertTrue(brightness(hit) < brightness(whole) * .85);
    }

    private static double brightness(Mesh m) {
        double sum = 0;
        for (int i = 0; i < m.faces(); i++) sum += ((m.rgb(i) >> 16) & 255) + ((m.rgb(i) >> 8) & 255) + (m.rgb(i) & 255);
        return sum / m.faces();
    }
}
