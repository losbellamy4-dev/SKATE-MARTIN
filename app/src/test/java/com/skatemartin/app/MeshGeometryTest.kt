package com.skatemartin.app

import com.skatemartin.app.render.BoardLayout
import com.skatemartin.app.render.DeckGeometry
import com.skatemartin.app.render.MeshBuilder
import com.skatemartin.app.render.MeshData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** Validates the procedural 3D geometry used by the OpenGL renderer (pure JVM, no GPU needed). */
class MeshGeometryTest {

    private fun assertValid(m: MeshData, name: String) {
        assertTrue("$name has triangles", m.indices.isNotEmpty() && m.indices.size % 3 == 0)
        assertTrue("$name indices in range", m.indices.all { it >= 0 && it < m.vertexCount })
        for (i in 0 until m.vertexCount) {
            val o = i * MeshData.STRIDE
            val n = sqrt(m.vertices[o + 3] * m.vertices[o + 3] + m.vertices[o + 4] * m.vertices[o + 4] + m.vertices[o + 5] * m.vertices[o + 5])
            assertEquals("$name normal $i is unit", 1f, n, 1e-3f)
            assertTrue("$name finite", (0 until MeshData.STRIDE).all { !m.vertices[o + it].isNaN() })
        }
    }

    @Test
    fun deckMeshesAreValid() {
        val d = DeckGeometry()
        assertValid(d.top(), "top")
        assertValid(d.bottom(), "bottom")
        assertValid(d.edge(), "edge")
    }

    @Test
    fun deckShapeHasRoundEndsAndKicktails() {
        val d = DeckGeometry()
        assertEquals(d.width / 2, d.halfWidth(0f), 1e-6f)
        assertEquals(0f, d.halfWidth(d.length / 2), 1e-3f)
        assertEquals(0f, d.height(0f), 1e-6f)
        assertEquals(0f, d.height(0.5f), 1e-6f)
        // Both kicks rise; the nose (+X) is a little higher than the tail.
        assertTrue(d.height(0.98f) > 0.08f)
        assertTrue(d.height(-0.98f) > 0.05f)
        assertTrue(d.height(0.98f) > d.height(-0.98f))
    }

    @Test
    fun topNormalsPointUpBottomNormalsDown() {
        val d = DeckGeometry()
        val top = d.top(); val bottom = d.bottom()
        for (i in 0 until top.vertexCount) assertTrue(top.vertices[i * MeshData.STRIDE + 4] > 0.5f)
        for (i in 0 until bottom.vertexCount) assertTrue(bottom.vertices[i * MeshData.STRIDE + 4] < -0.5f)
    }

    @Test
    fun primitivesAreValid() {
        assertValid(MeshBuilder().box(0f, 0f, 0f, 1f, 2f, 3f).build(), "box")
        assertValid(MeshBuilder().cylinderZ(0.1f, 0.05f, 16).build(), "cylinder")
        assertValid(MeshBuilder().planeY(0f, 0f, 0f, 60f, 60f).build(), "plane")
        assertValid(MeshBuilder().ndcQuad(0.99f).build(), "ndc")
        val box = MeshBuilder().box(0f, 0f, 0f, 1f, 2f, 3f).build()
        assertEquals(24, box.vertexCount)
        assertEquals(36, box.indices.size)
    }

    @Test
    fun wheelsTouchTheGroundAtRideHeight() {
        assertEquals(0.2f, BoardLayout.RIDE_HEIGHT, 1e-6f)
        // Lowest wheel point when level: deck top at RIDE_HEIGHT → wheel bottom at y = 0.
        val bottom = BoardLayout.RIDE_HEIGHT + BoardLayout.AXLE_Y - BoardLayout.WHEEL_RADIUS
        assertTrue(abs(bottom) < 1e-6f)
    }
}
