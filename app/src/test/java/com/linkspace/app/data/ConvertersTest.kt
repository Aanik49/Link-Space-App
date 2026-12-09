package com.linkspace.app.data

import com.linkspace.app.data.local.Converters
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.SyncOperationType
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {
    private val converters = Converters()

    @Test fun itemType_roundTrips() {
        ItemType.entries.forEach {
            assertEquals(it, converters.stringToItemType(converters.itemTypeToString(it)))
        }
    }

    @Test fun unknownItemType_fallsBackToLink() {
        assertEquals(ItemType.LINK, converters.stringToItemType("HOLOGRAM"))
    }

    @Test fun unknownSyncOperation_fallsBackToUpdate() {
        assertEquals(SyncOperationType.UPDATE, converters.stringToSyncOp("???"))
    }
}
