package com.alienledger

import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

/** 이 거리 안에서 쓴 돈은 한 구역으로 친다. 실내 위치 오차(수십 m) 때문에 같은 가게도 매번 조금씩 다르게 찍힌다. */
private const val ZONE_RADIUS_M = 100.0

/** 지도에서 UFO끼리 이만큼은 떨어져야 금액을 읽을 수 있다. */
private const val UFO_GAP_DP = 64

/** 외계인이 쳐들어온 구역. records는 최근 것부터. */
class Zone(val place: Place, val records: List<Record>) {
    /** 구역 중심이 된 기록의 id. 기록을 고쳐도 같은 구역이면 바뀌지 않는다. */
    val id: Long = records.filter { it.place == place }.minOf { it.id }
    val total: Long = records.sumOf { it.amount }

    /** 이 구역에서 돈을 가장 많이 쓴 가게 이름 */
    val name: String = run {
        val byMerchant = records.filter { it.merchant.isNotBlank() }
            .groupBy { it.merchant.trim() }
            .mapValues { (_, rs) -> rs.sumOf { it.amount } }
        val top = byMerchant.maxByOrNull { it.value }?.key ?: "이름 없는 곳"
        if (byMerchant.size > 1) "$top 외 ${byMerchant.size - 1}곳" else top
    }
}

/** 위치가 있는 지출을 가까운 것끼리 묶어, 많이 쓴 구역부터 돌려준다. */
fun invasionZones(records: List<Record>): List<Zone> {
    val placed = records.filter { it.type == EntryType.EXPENSE && it.amount > 0 && it.place != null }
        .sortedBy { it.place!!.accuracy } // 가장 정확하게 찍힌 곳이 구역의 중심이 된다
    return groupNear(placed, ZONE_RADIUS_M) { it.place!! }
        .map { rs -> Zone(rs.first().place!!, rs.sortedByDescending { it.time }) }
        .sortedByDescending { it.total }
}

/** 지금 배율에서 UFO 하나로 합쳐 보이는 구역들(많이 쓴 것부터). UFO는 그중 가장 많이 쓴 구역 위에 뜬다. */
class Swarm(val zones: List<Zone>) {
    val id: Long = zones.first().id
    val place: Place = zones.first().place
    val total: Long = zones.sumOf { it.total }
}

/**
 * UFO끼리 가릴 만큼 가까운 구역을 합쳐, 많이 쓴 것부터 돌려준다. 확대할수록 갈라져서 골목까지 확대하면 구역마다 하나씩 뜬다.
 *
 * @param zones [invasionZones]가 돌려준 순서 그대로
 */
fun swarms(zones: List<Zone>, zoom: Double): List<Swarm> {
    if (zones.isEmpty()) return emptyList()
    // 웹 지도는 배율 0에서 지구 둘레가 512dp이고, 배율이 1 늘 때마다 두 배로 커진다
    val metersPerDp = 40_075_017 * cos(Math.toRadians(zones.first().place.lat)) / (512 * 2.0.pow(zoom))
    return groupNear(zones, UFO_GAP_DP * metersPerDp) { it.place }
        .map(::Swarm)
        .sortedByDescending { it.total }
}

/** 앞에서부터 보면서 radiusM 안에 있는 것끼리 묶는다. 각 묶음의 첫 번째가 그 중심이다. */
private fun <T> groupNear(items: List<T>, radiusM: Double, place: (T) -> Place): List<List<T>> {
    val groups = mutableListOf<MutableList<T>>()
    for (item in items) {
        val near = groups.minByOrNull { meters(place(it.first()), place(item)) }
        if (near != null && meters(place(near.first()), place(item)) <= radiusM) near += item
        else groups += mutableListOf(item)
    }
    return groups
}

/** 표식의 크기(0~1). 넓이가 금액에 비례하도록 제곱근을 쓴다. */
fun heat(total: Long, max: Long): Float = if (max <= 0) 0f else sqrt(total.toDouble() / max).toFloat()

/** 좁은 표식에 쓰는 금액: 8,900원, 4.5만원, 120만원, 1.2억원 */
fun shortWon(amount: Long): String {
    fun trim(v: Double) = String.format(Locale.US, "%.1f", v).removeSuffix(".0")
    return when {
        amount < 10_000 -> won(amount)
        amount < 1_000_000 -> trim(amount / 10_000.0) + "만원"
        amount < 100_000_000 -> "${amount / 10_000}만원"
        else -> trim(amount / 100_000_000.0) + "억원"
    }
}

/** 두 지점 사이 거리(m). 가까운지만 보면 되니 평면으로 계산해도 충분하다. */
private fun meters(a: Place, b: Place): Double {
    val dy = (b.lat - a.lat) * 111_320
    val dx = (b.lon - a.lon) * 111_320 * cos(Math.toRadians(a.lat))
    return hypot(dx, dy)
}
