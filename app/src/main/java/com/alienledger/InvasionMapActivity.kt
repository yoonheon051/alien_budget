package com.alienledger

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private val Bg = Color(0xFFF6F3EA)
private val Yellow = Color(0xFFFFD43B)
private val Ink = Color(0xFF1B1B1B)
private val Expense = Color(0xFFE5383B)
private val Caption = Color(0xFF6B6B6B)

/** 외계인 침공지도: 결제한 자리를 지도에 찍고, 어디서 돈을 많이 썼는지 순위로 보여준다. */
class InvasionMapActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_PERIOD = "period"

        fun intent(c: Context, period: Period) =
            Intent(c, InvasionMapActivity::class.java).putExtra(EXTRA_PERIOD, period.name)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val period = intent.getStringExtra(EXTRA_PERIOD)?.let(Period::valueOf) ?: Period.MONTH
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Ink)) {
                InvasionMapScreen(period, onBack = ::finish)
            }
        }
    }
}

@Composable
private fun InvasionMapScreen(initialPeriod: Period, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val records by RecordStore.records.collectAsState()
    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    val spent = remember(records, period) {
        val since = period.start()
        records.filter { it.type == EntryType.EXPENSE && it.amount > 0 && it.time >= since }
    }
    val zones = remember(spent) { invasionZones(spent) }
    val unplaced = spent.filter { it.place == null }

    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(selectedId) {
        val i = zones.indexOfFirst { it.id == selectedId }
        if (i >= 0) list.animateScrollToItem(i + 1) // 0번은 제목
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        Header(period, onPeriod = { period = it; selectedId = null }, onBack = onBack)

        Box(Modifier.fillMaxWidth().weight(1f)) {
            InvasionMap(
                zones = zones,
                selectedId = selectedId,
                fitKey = period to zones.isEmpty(), // 지도를 보는 중에 첫 기록이 생겨도 그리로 간다
                onSelect = { selectedId = it },
                modifier = Modifier.fillMaxSize(),
            )
            if (!isOnline()) {
                Text(
                    "인터넷이 없어서 지도 그림이 안 나올 수 있어요",
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(12.dp)
                        .background(Color(0xFF3A424B), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Text(
                "OpenFreeMap © OpenMapTiles Data from OpenStreetMap",
                color = Color(0xFF9AA4AE),
                fontSize = 9.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright"))) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().weight(1f),
            // 고른 구역이 맨 위로 올라왔을 때 앞줄이 잘려 보이지 않게, 위 여백을 줄 간격과 맞춘다
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LocationCard()
                    if (zones.isEmpty()) {
                        Text(
                            if (records.any { it.place != null }) "이 기간에는 침공당한 곳이 없어요."
                            else "아직 침공당한 곳이 없어요.\n카드로 결제하면 그 자리가 지도에 찍혀요.",
                            color = Caption,
                            fontSize = 14.sp,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("가장 많이 털린 곳", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                            Spacer(Modifier.weight(1f))
                            Text("${zones.size}곳 · ${won(zones.sumOf { it.total })}", fontSize = 13.sp, color = Caption)
                        }
                    }
                }
            }
            itemsIndexed(zones, key = { _, z -> z.id }) { i, zone ->
                val selected = zone.id == selectedId
                Column {
                    ZoneRow(
                        rank = i + 1,
                        zone = zone,
                        share = zone.total.toFloat() / zones.first().total,
                        selected = selected,
                        onClick = { selectedId = if (selected) null else zone.id },
                    )
                    AnimatedVisibility(selected) {
                        Column(Modifier.padding(start = 12.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            zone.records.forEach { r ->
                                RecordRow(r, onClick = { ctx.startActivity(Invasion.intent(ctx, r.id, skipIntro = true)) })
                            }
                        }
                    }
                }
            }
            if (unplaced.isNotEmpty()) {
                item {
                    Text(
                        "위치를 모르는 지출 ${unplaced.size}건(${won(unplaced.sumOf { it.amount })})은 지도에 없어요.",
                        color = Caption,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** 인터넷에 연결돼 있는지. 끊기거나 다시 붙으면 바로 바뀐다. */
@Composable
private fun isOnline(): Boolean {
    val cm = LocalContext.current.getSystemService(ConnectivityManager::class.java)
    val online by produceState(cm.activeNetwork != null) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { value = true }
            override fun onLost(network: Network) { value = false }
        }
        cm.registerDefaultNetworkCallback(callback)
        awaitDispose { cm.unregisterNetworkCallback(callback) }
    }
    return online
}

@Composable
private fun Header(period: Period, onPeriod: (Period) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Yellow).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 16.dp, top = 6.dp)) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "뒤로", tint = Ink) }
            Text("외계인 침공지도", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Ink)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Period.entries.forEach { p ->
                FilterChip(
                    selected = period == p,
                    onClick = { onPeriod(p) },
                    label = { Text(p.label, fontWeight = if (period == p) FontWeight.Bold else FontWeight.Normal) },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = Ink,
                        selectedContainerColor = Ink,
                        selectedLabelColor = Yellow,
                    ),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = period == p, borderColor = Ink),
                )
            }
        }
    }
}

/** 순위 한 줄. 막대 길이는 1위와 견준 금액이다. */
@Composable
private fun ZoneRow(rank: Int, zone: Zone, share: Float, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Yellow else Color.White)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text("$rank", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink, modifier = Modifier.width(32.dp))
        Column(Modifier.weight(1f)) {
            Text(zone.name, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(
                Modifier
                    .padding(vertical = 5.dp)
                    .fillMaxWidth(share.coerceAtLeast(0.02f))
                    .height(6.dp)
                    .background(Expense, RoundedCornerShape(3.dp)),
            )
            Text("${zone.records.size}번 침공", fontSize = 12.sp, color = if (selected) Ink else Caption)
        }
        Spacer(Modifier.width(12.dp))
        Text(won(zone.total), fontWeight = FontWeight.Bold, color = if (selected) Ink else Expense)
    }
}

private enum class LocationIssue(val title: String, val desc: String, val action: String) {
    DENIED(
        "위치를 허용하면 결제한 곳이 지도에 찍혀요",
        "결제로 외계인이 왔을 때만 위치를 읽고, 폰 안에만 저장해요.\n정확한 위치와 앱 사용 중에만 허용을 골라주세요.",
        "위치 허용",
    ),
    APPROXIMATE(
        "정확한 위치가 필요해요",
        "대략적인 위치는 2km쯤 빗나가서 어느 가게인지 알 수 없어요.",
        "정확한 위치 허용",
    ),
    OFF("폰의 위치가 꺼져 있어요", "위치를 켜야 결제한 곳을 지도에 찍을 수 있어요.", "위치 켜기");

    companion object {
        fun check(c: Context): LocationIssue? = when {
            Permissions.location(c) ->
                if (LocationManagerCompat.isLocationEnabled(c.getSystemService(LocationManager::class.java))) null else OFF
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED -> APPROXIMATE
            else -> DENIED
        }
    }
}

/** 위치를 못 읽는 상태면 켜는 방법을 알려준다. 문제가 없으면 아무것도 그리지 않는다. */
@Composable
private fun LocationCard() {
    val ctx = LocalContext.current
    var issue by remember { mutableStateOf(LocationIssue.check(ctx)) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { issue = LocationIssue.check(ctx) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val now = LocationIssue.check(ctx)
        // 달라진 게 없고 다시 물을 수도 없으면 시스템이 창을 더 띄우지 않는 상태라 설정으로 안내한다
        blocked = now == issue &&
            !ActivityCompat.shouldShowRequestPermissionRationale(ctx as Activity, Manifest.permission.ACCESS_FINE_LOCATION)
        issue = now
    }
    val i = issue ?: return

    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(i.title, fontWeight = FontWeight.Bold, color = Ink)
            Text(i.desc, fontSize = 13.sp, color = Caption)
            Button(
                onClick = {
                    when {
                        i == LocationIssue.OFF -> ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        blocked -> ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                        )
                        else -> request.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (blocked && i != LocationIssue.OFF) "설정에서 켜기" else i.action)
            }
        }
    }
}
