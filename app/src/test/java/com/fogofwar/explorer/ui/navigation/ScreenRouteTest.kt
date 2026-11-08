package com.fogofwar.explorer.ui.navigation

import org.junit.Assert.*
import org.junit.Test

class ScreenRouteTest {

    @Test
    fun testScreenRouteItemsAreNotNullAndContainAllTabs() {
        val items = ScreenRoute.items
        assertEquals(4, items.size)
        items.forEach { item ->
            assertNotNull("Item in ScreenRoute.items must not be null", item)
            assertNotNull("Item route must not be null", item.route)
            assertNotNull("Item title must not be null", item.title)
            assertNotNull("Item icon must not be null", item.icon)
        }
        assertEquals(ScreenRoute.Scout, items[0])
        assertEquals(ScreenRoute.Expeditions, items[1])
        assertEquals(ScreenRoute.Intelligence, items[2])
        assertEquals(ScreenRoute.Settings, items[3])
    }
}
