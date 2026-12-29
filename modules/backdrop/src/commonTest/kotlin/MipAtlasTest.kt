package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.MipMatte
import top.ltfan.m3x.backdrop.effects.atlasSize
import top.ltfan.m3x.backdrop.effects.mipInteriorTile
import top.ltfan.m3x.backdrop.effects.mipMatteSlot
import top.ltfan.m3x.backdrop.effects.mipProducerRegions
import top.ltfan.m3x.backdrop.effects.packMipAtlas
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryCache

class MipAtlasTest {
    @Test
    fun matteSlotRespectsShadowPaddingAndBilinearGuards() {
        assertEquals(
            IntRect(136, 136, 717, 1168),
            mipMatteSlot(
                Rect(21.5f, 21.5f, 818.5f, 1501.5f),
                IntRect(-112, -112, 952, 1635),
                IntSize(464, 1032),
                IntSize(117, 288),
            ),
        )
        fun slot(width: Int, height: Int) =
            mipMatteSlot(
                Rect(0f, 0f, 104f, 84f),
                IntRect(0, 0, width, height),
                IntSize(80, 80),
                IntSize(20, 20),
            )
        assertEquals(IntRect(2, 2, 102, 82), slot(104, 84))
        assertEquals(null, slot(103, 84))
        assertEquals(null, slot(104, 83))
    }

    private val chain = listOf(IntSize(401, 257), IntSize(201, 129), IntSize(101, 65))

    @Test
    fun interiorUsesOnlySpareAtlasSpaceIncludingBilinearGuards() {
        val packed = IntSize(120, 160)
        val area = Size(257f, 319f)
        val below = IntRect(0, 160, 187, 600)
        val beside = IntRect(120, 0, 500, 242)
        assertEquals(IntRect(120, 0, 187, 82), mipInteriorTile(packed, below, area))
        assertEquals(IntRect(0, 160, 67, 242), mipInteriorTile(packed, beside, area))
        assertEquals(null, mipInteriorTile(packed, below, Size(261f, 319f)))
        assertEquals(null, mipInteriorTile(packed, beside, Size(257f, 321f)))
        assertEquals(null, mipInteriorTile(packed, beside, Size(480f, 319f)))
    }

    @Test
    fun matteKeepsItsSideAcrossNearTiesButMovesForLargeSavings() {
        val atlas = IntSize(100, 100)
        val geometry =
            BoundaryGeometryCache()
                .resolve(
                    RectangleShape,
                    Size(400f, 400f),
                    LayoutDirection.Ltr,
                    Density(1f),
                )
                .geometry
        fun below(height: Int, previous: Boolean?) =
            MipMatte(geometry, IntRect(0, 0, 400, height), null, Offset.Zero)
                .place(atlas, previous)
                .left == 0
        assertEquals(true, below(401, null))
        assertEquals(false, below(399, null))
        assertEquals(true, below(399, true))
        assertEquals(false, below(401, false))
        assertEquals(false, below(200, true))
        assertEquals(true, below(800, false))
    }

    @Test
    fun croppedTilesRetainTheirVirtualGridAndGatherSupport() {
        val tiles = packMipAtlas(chain, 1, Rect(160f, 96f, 240f, 160f), IntSize(80, 64))
        assertEquals(chain.drop(1), tiles.map { it.level.size })
        assertTrue(!tiles[0].bounds.overlaps(tiles[1].bounds))
        val regions = mipProducerRegions(chain, tiles)
        assertEquals(IntRect(39, 23, 62, 42), regions.last())
        assertEquals(IntRect(144, 80, 257, 177), regions.first())
        assertTrue(regions[1].width > tiles.first().bounds.width)
        assertTrue(tiles.atlasSize().width < 100)
    }

    @Test
    fun wrappedReadsPreserveAllEdgesAndUnpackedPredecessors() {
        val tiles = packMipAtlas(chain, 2, null, IntSize.Zero)
        assertEquals(chain, mipProducerRegions(chain, tiles).map { it.size })
        assertEquals(chain.last(), tiles.atlasSize())
    }
}
