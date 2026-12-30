package spacecolony.voxel;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VoxelModelTest {
    @Test void touchingVoxelsHideTheirSharedFaces_andTheUnderside() {
        VoxelModel v = new VoxelModel(4, 4, 4).box(1, 0, 1, 2, 1, 1, 0xffffff);
        assertEquals(8, v.mesh().faces()); // 2 tops, 2 ends, 4 long sides
    }

    @Test void fourQuarterTurnsComeBackRound_andOneSwapsWidthAndDepth() {
        VoxelModel v = new VoxelModel(8, 2, 16).box(0, 0, 15, 1, 1, 1, 0x123456);
        VoxelModel q = v.turned(1);
        assertEquals(16, q.w);
        assertEquals(8, q.d);
        assertTrue(q.solid(0, 0, 0));
        assertTrue(v.turned(4).solid(0, 0, 15));
    }

    @Test void aHalfBuiltModelStopsAtItsLayer() {
        VoxelModel v = new VoxelModel(2, 8, 2).box(0, 0, 0, 2, 8, 2, 0x888888);
        assertEquals(8, v.top());
        Mesh half = v.mesh(3);
        float top = 0;
        for (int i = 0; i < half.faces(); i++) if (half.dir(i) == Mesh.PY) top = Math.max(top, half.at(i, 1));
        assertEquals(3f / VoxelModel.PER_TILE, top);
    }

    @Test void wreckedKeepsTheGroundLayer() {
        VoxelModel v = new VoxelModel(16, 16, 16).box(0, 0, 0, 16, 16, 16, 0xffffff), w = v.wrecked();
        int missing = 0;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            assertTrue(w.solid(x, 0, z));
            for (int y = 0; y < 16; y++) if (!w.solid(x, y, z)) missing++;
        }
        assertTrue(missing > 100);
    }
}
