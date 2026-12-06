package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.m3x.backdrop.highlight.HighlightCompactSingleTilePixelBudget
import top.ltfan.m3x.backdrop.highlight.HighlightContourSingleTilePixelBudget
import top.ltfan.m3x.backdrop.highlight.HighlightTiles

class HighlightTilesTest {
    @Test
    fun smallSurfacesUseOneCompleteTile() {
        val tiles = HighlightTiles()

        tiles.prepare(
            IntSize(512, 512),
            HighlightCompactSingleTilePixelBudget,
            Rect(160f, 160f, 352f, 352f),
            8f,
        )

        assertEquals(1, tiles.count)
        assertEquals(IntRect(0, 0, 512, 512), tiles[0])
    }

    @Test
    fun lightBandBudgetFallsBackAboveCompactArea() {
        val tiles = HighlightTiles()

        tiles.prepare(
            IntSize(513, 512),
            HighlightCompactSingleTilePixelBudget,
            Rect(160f, 160f, 352f, 352f),
            8f,
        )

        assertEquals(4, tiles.count)
        assertEquals(IntRect(0, 0, 513, 169), tiles[0])
        assertEquals(IntRect(0, 343, 513, 512), tiles[1])
        assertEquals(IntRect(0, 169, 169, 343), tiles[2])
        assertEquals(IntRect(343, 169, 513, 343), tiles[3])
    }

    @Test
    fun contourBudgetUsesOneTileThroughWideModerateSurfaces() {
        val tiles = HighlightTiles()

        tiles.prepare(
            IntSize(1024, 512),
            HighlightContourSingleTilePixelBudget,
            Rect(160f, 160f, 864f, 352f),
            8f,
        )

        assertEquals(1, tiles.count)
        assertEquals(IntRect(0, 0, 1024, 512), tiles[0])
    }

    @Test
    fun contourBudgetRetainsDisjointTilesAboveItsArea() {
        val tiles = HighlightTiles()

        tiles.prepare(
            IntSize(1025, 512),
            HighlightContourSingleTilePixelBudget,
            Rect(160f, 160f, 865f, 352f),
            8f,
        )

        assertEquals(4, tiles.count)
        assertEquals(IntRect(0, 0, 1025, 169), tiles[0])
        assertEquals(IntRect(0, 343, 1025, 512), tiles[1])
        assertEquals(IntRect(0, 169, 169, 343), tiles[2])
        assertEquals(IntRect(856, 169, 1025, 343), tiles[3])
    }
}
