package com.alienledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InvasionZonesTest {
    private val gangnam = Place(37.4979, 127.0276, 20f)

    private fun spend(id: Long, amount: Long, merchant: String, place: Place?, type: EntryType = EntryType.EXPENSE) =
        Record(id, amount, merchant, type, "food", time = id, source = "test", place = place)

    /** 북쪽으로 m미터 떨어진 곳 */
    private fun Place.north(m: Double, accuracy: Float = this.accuracy) = Place(lat + m / 111_320, lon, accuracy)

    @Test fun mergesNearbyAndRanksByTotal() {
        val zones = invasionZones(
            listOf(
                spend(1, 5_000, "스타벅스 강남점", gangnam),
                spend(2, 30_000, "백화점", gangnam.north(3_000.0)),
                spend(3, 40_000, "고깃집", gangnam.north(60.0)),
            )
        )
        assertEquals(listOf(45_000L, 30_000L), zones.map { it.total })
        assertEquals("고깃집 외 1곳", zones[0].name)
        assertEquals("최근 기록부터", listOf(3L, 1L), zones[0].records.map { it.id })
    }

    @Test fun keepsPlacesFartherThanRadiusApart() {
        assertEquals(2, invasionZones(listOf(spend(1, 1_000, "A", gangnam), spend(2, 1_000, "B", gangnam.north(130.0)))).size)
    }

    @Test fun centersOnMostAccurateFix() {
        val precise = gangnam.north(50.0, accuracy = 8f)
        val zone = invasionZones(listOf(spend(1, 1_000, "A", gangnam), spend(2, 1_000, "A", precise))).single()
        assertEquals(precise, zone.place)
        assertEquals(2L, zone.id)
        assertEquals("같은 가게는 한 번만", "A", zone.name)
    }

    @Test fun skipsIncomeUnknownPlaceAndEmptyAmount() {
        assertTrue(
            invasionZones(
                listOf(
                    spend(1, 1_000, "월급", gangnam, EntryType.INCOME),
                    spend(2, 1_000, "위치 모름", null),
                    spend(3, 0, "금액 없음", gangnam),
                )
            ).isEmpty()
        )
    }

    @Test fun namesZoneWithoutMerchant() {
        assertEquals("이름 없는 곳", invasionZones(listOf(spend(1, 1_000, " ", gangnam))).single().name)
    }

    @Test fun mergesOverlappingUfosUntilZoomedIn() {
        val zones = invasionZones(
            listOf(
                spend(1, 100_000, "백화점", gangnam),
                spend(2, 60_000, "고깃집", gangnam.north(2_000.0)),
                spend(3, 50_000, "카페", gangnam.north(3_000.0)),
                spend(4, 90_000, "시장", gangnam.north(20_000.0)),
            )
        )
        // 배율 10이면 1dp가 약 60m라 64dp는 약 3.9km다
        val far = swarms(zones, 10.0)
        assertEquals(listOf(210_000L, 90_000L), far.map { it.total })
        assertEquals("가장 많이 쓴 구역 위에 뜬다", gangnam, far[0].place)
        assertEquals(listOf(1L, 2L, 3L), far[0].zones.map { it.id })

        assertEquals("골목까지 확대하면 하나씩", 4, swarms(zones, 15.5).size)
        assertTrue(swarms(emptyList(), 10.0).isEmpty())
    }

    @Test fun ranksMergedUfosByTheirSum() {
        val zones = invasionZones(
            listOf(
                spend(1, 50_000, "혼자 떨어진 곳", gangnam.north(50_000.0)),
                spend(2, 40_000, "모인 곳 A", gangnam),
                spend(3, 30_000, "모인 곳 B", gangnam.north(500.0)),
            )
        )
        assertEquals(listOf(70_000L, 50_000L), swarms(zones, 10.0).map { it.total })
    }

    @Test fun heatIsProportionalToArea() {
        assertEquals(1f, heat(40_000, 40_000), 0.001f)
        assertEquals("금액이 1/4이면 지름은 절반", 0.5f, heat(10_000, 40_000), 0.001f)
        assertEquals(0f, heat(0, 0), 0f)
    }

    @Test fun shortMoney() {
        assertEquals("8,900원", shortWon(8_900))
        assertEquals("1만원", shortWon(10_000))
        assertEquals("4.5만원", shortWon(45_000))
        assertEquals("123만원", shortWon(1_234_567))
        assertEquals("1.2억원", shortWon(120_000_000))
    }
}
