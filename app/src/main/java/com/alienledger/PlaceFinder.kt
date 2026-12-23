package com.alienledger

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class PlaceSearch { RUNNING, FAILED }

/**
 * 결제 직후 폰이 있는 곳을 찾아 기록에 붙인다.
 *
 * "앱 사용 중에만 허용" 권한은 앱 화면이 보일 때만 위치를 준다. 그래서 알림을 듣는 서비스가 아니라
 * 결제 직후 떠 있는 침공 화면에서 시작한다. 덕분에 "항상 허용"을 받지 않아도 된다.
 *
 * 결제는 대부분 실내에서 하니 GPS만으로는 못 잡는다. 켜져 있는 위치 제공자(GPS·와이파이·기지국)를 다 듣고,
 * 더 정확한 값이 오면 바꿔 넣는다.
 */
object PlaceFinder {
    private const val TIMEOUT_MS = 20_000L
    private const val MAX_FIX_AGE_MS = 10_000L // 이보다 오래된 위치는 결제하기 전에 지나온 곳일 수 있다
    private const val MAX_DELAY_MS = 2 * 60_000L // 알림을 한참 뒤에 눌렀으면 이미 다른 곳이다
    private const val GOOD_M = 50f // 이만큼 정확하면 그만 찾는다
    private const val USABLE_M = 500f // 이보다 부정확하면 엉뚱한 곳에 찍히니 버린다

    private val scope = MainScope()
    private val jobs = mutableMapOf<Long, Job>()

    /** 위치를 찾는 중이거나 끝내 못 찾은 기록. 찾으면 기록에 붙고 여기서는 빠진다. */
    val searches: StateFlow<Map<Long, PlaceSearch>> get() = _searches
    private val _searches = MutableStateFlow<Map<Long, PlaceSearch>>(emptyMap())

    fun start(c: Context, r: Record) {
        if (r.type != EntryType.EXPENSE || r.place != null || r.id in jobs) return
        if (System.currentTimeMillis() - r.time > MAX_DELAY_MS) return
        if (!Permissions.location(c)) return
        val app = c.applicationContext
        jobs[r.id] = scope.launch {
            _searches.update { it + (r.id to PlaceSearch.RUNNING) }
            withTimeoutOrNull(TIMEOUT_MS) { follow(app, r.id) }
            val found = RecordStore.get(r.id)?.place != null
            _searches.update { if (found) it - r.id else it + (r.id to PlaceSearch.FAILED) }
            jobs -= r.id
        }
    }

    fun stop(recordId: Long) {
        jobs.remove(recordId)?.cancel()
        _searches.update { it - recordId }
    }

    private suspend fun follow(c: Context, recordId: Long) {
        var best = Float.MAX_VALUE
        locations(c).first { loc ->
            if (loc.accuracy < best) {
                best = loc.accuracy
                RecordStore.setPlace(recordId, Place(loc.latitude, loc.longitude, loc.accuracy))
            }
            best <= GOOD_M
        }
    }

    @SuppressLint("MissingPermission") // start()에서 확인한다
    private fun locations(c: Context): Flow<Location> = callbackFlow {
        val lm = c.getSystemService(LocationManager::class.java)
        val listener = LocationListenerCompat { trySend(it) }
        val request = LocationRequestCompat.Builder(1_000L)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()
        lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }.forEach { provider ->
            lm.getLastKnownLocation(provider)?.let { trySend(it) }
            LocationManagerCompat.requestLocationUpdates(lm, provider, request, ContextCompat.getMainExecutor(c), listener)
        }
        awaitClose { LocationManagerCompat.removeUpdates(lm, listener) }
    }.filter {
        val ageMs = (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000
        it.hasAccuracy() && it.accuracy <= USABLE_M && ageMs <= MAX_FIX_AGE_MS
    }
}
