package com.alienledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordStoreTest {
    /** v0.1이 저장한 파일. 못 읽으면 기록이 통째로 사라지니 반드시 읽혀야 한다. */
    @Test fun readsRecordsSavedBeforePlacesExisted() {
        val r = RecordStore.decode(
            """[{"id":1,"amount":600,"merchant":"멜론플랫폼","type":"EXPENSE","category":null,"time":1765000000000,"source":"com.kbcard.cxh.appcard"}]"""
        ).single()
        assertEquals(600L, r.amount)
        assertEquals("멜론플랫폼", r.merchant)
        assertNull(r.category)
        assertNull(r.place)
    }

    @Test fun keepsPlaceThroughSaveAndLoad() {
        val placed = Record(1, 4_500, "스타벅스 강남점", EntryType.EXPENSE, "cafe", 1L, "test", Place(37.4979, 127.0276, 12.5f))
        val unplaced = placed.copy(id = 2, place = null)
        assertEquals(listOf(placed, unplaced), RecordStore.decode(RecordStore.encode(listOf(placed, unplaced))))
    }
}
