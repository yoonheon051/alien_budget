package com.alienledger

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class EntryType { EXPENSE, INCOME }

data class Category(val key: String, val emoji: String, val label: String)

val EXPENSE_CATEGORIES = listOf(
    Category("food", "🍚", "식비"),
    Category("cafe", "☕", "카페·간식"),
    Category("store", "🏪", "편의점"),
    Category("transport", "🚌", "교통"),
    Category("shopping", "🛍️", "쇼핑"),
    Category("living", "🏠", "생활"),
    Category("culture", "🎮", "문화·여가"),
    Category("health", "💊", "의료·건강"),
    Category("etc", "👾", "기타"),
)

val INCOME_CATEGORIES = listOf(
    Category("salary", "💰", "월급"),
    Category("allowance", "🎁", "용돈"),
    Category("refund", "↩️", "환급·환불"),
    Category("side", "💼", "부수입"),
    Category("interest", "🏦", "이자"),
    Category("etc_in", "✨", "기타"),
)

fun categoryOf(key: String?): Category? =
    (EXPENSE_CATEGORIES + INCOME_CATEGORIES).firstOrNull { it.key == key }

/** 결제가 감지됐을 때 폰이 있던 곳. accuracy는 오차 반경(m). */
data class Place(val lat: Double, val lon: Double, val accuracy: Float)

/**
 * category == null 이면 아직 분류 안 한(외계인한테서 도망친) 기록.
 * place == null 이면 위치를 모르는 기록(권한 없음, 직접 기록, 위치를 못 찾음)이라 침공지도에 안 나온다.
 */
data class Record(
    val id: Long,
    val amount: Long,
    val merchant: String,
    val type: EntryType,
    val category: String?,
    val time: Long,
    val source: String,
    val place: Place? = null,
) {
    val pending get() = category == null
}

object RecordStore {
    private val _records = MutableStateFlow<List<Record>>(emptyList())
    val records: StateFlow<List<Record>> = _records
    private var file: File? = null

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "records.json")
        file = f
        _records.value = runCatching { decode(f.readText()) }.getOrDefault(emptyList())
    }

    fun get(id: Long): Record? = _records.value.firstOrNull { it.id == id }

    @Synchronized
    fun add(amount: Long, merchant: String, type: EntryType, source: String): Record {
        var id = System.currentTimeMillis()
        while (_records.value.any { it.id == id }) id++
        val r = Record(id, amount, merchant, type, null, System.currentTimeMillis(), source)
        save(listOf(r) + _records.value)
        return r
    }

    /** 위치는 화면이 떠 있는 동안 뒤늦게 들어온다. 화면이 들고 있던 옛 값으로 덮어쓰지 않게 [setPlace]로만 바꾼다. */
    @Synchronized
    fun update(record: Record) {
        save(_records.value.map { if (it.id == record.id) record.copy(place = it.place) else it })
    }

    @Synchronized
    fun setPlace(id: Long, place: Place?) {
        save(_records.value.map { if (it.id == id) it.copy(place = place) else it })
    }

    @Synchronized
    fun delete(id: Long) {
        save(_records.value.filterNot { it.id == id })
    }

    private fun save(list: List<Record>) {
        val sorted = list.sortedByDescending { it.time }
        _records.value = sorted
        file?.writeText(encode(sorted))
    }

    internal fun encode(list: List<Record>): String = JSONArray().apply {
        list.forEach {
            put(JSONObject().apply {
                put("id", it.id)
                put("amount", it.amount)
                put("merchant", it.merchant)
                put("type", it.type.name)
                put("category", it.category ?: JSONObject.NULL)
                put("time", it.time)
                put("source", it.source)
                it.place?.let { p ->
                    put("lat", p.lat)
                    put("lon", p.lon)
                    put("accuracy", p.accuracy.toDouble())
                }
            })
        }
    }.toString()

    internal fun decode(s: String): List<Record> {
        val arr = JSONArray(s)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Record(
                id = o.getLong("id"),
                amount = o.getLong("amount"),
                merchant = o.optString("merchant"),
                type = runCatching { EntryType.valueOf(o.getString("type")) }.getOrDefault(EntryType.EXPENSE),
                category = if (o.isNull("category")) null else o.getString("category"),
                time = o.getLong("time"),
                source = o.optString("source"),
                place = if (o.has("lat") && o.has("lon")) {
                    Place(o.getDouble("lat"), o.getDouble("lon"), o.optDouble("accuracy", 0.0).toFloat())
                } else null,
            )
        }
    }
}
