package com.alienledger

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFFF6F3EA)
private val Yellow = Color(0xFFFFD43B)
private val Ink = Color(0xFF1B1B1B)
private val Expense = Color(0xFFE5383B)
private val Income = Color(0xFF2F6FED)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Ink)) {
                HomeScreen()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen() {
    val ctx = LocalContext.current
    val records by RecordStore.records.collectAsState()

    var hasListener by remember { mutableStateOf(Permissions.notificationAccess(ctx)) }
    var hasOverlay by remember { mutableStateOf(Permissions.overlay(ctx)) }
    var hasNotif by remember { mutableStateOf(Permissions.postNotifications(ctx)) }
    var hasLocation by remember { mutableStateOf(Permissions.location(ctx)) }
    var enabled by remember { mutableStateOf(Prefs.enabled(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasListener = Permissions.notificationAccess(ctx)
        hasOverlay = Permissions.overlay(ctx)
        hasNotif = Permissions.postNotifications(ctx)
        hasLocation = Permissions.location(ctx)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasNotif = it
    }

    var period by remember { mutableStateOf(Period.MONTH) }
    val since = period.start()
    val inPeriod = records.filter { it.time >= since }
    val spent = inPeriod.filter { it.type == EntryType.EXPENSE }.sumOf { it.amount }
    val earned = inPeriod.filter { it.type == EntryType.INCOME }.sumOf { it.amount }
    val pending = records.filter { it.pending }
    val done = inPeriod.filterNot { it.pending }
    var deleteTarget by remember { mutableStateOf<Record?>(null) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 테스트 침공: 좌측 상단 외계인을 누르면 실행
                Alien(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            val r = RecordStore.add(600, "테스트 편의점", EntryType.EXPENSE, "test")
                            ctx.startActivity(Invasion.intent(ctx, r.id))
                        },
                    mood = if (pending.isEmpty()) AlienMood.HAPPY else AlienMood.HUNGRY,
                )
                Spacer(Modifier.width(10.dp))
                Text("외계인 가계부", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it; Prefs.setEnabled(ctx, it) },
                )
            }
            if (!enabled) Text("침공 꺼짐: 결제해도 외계인이 오지 않아요", color = Color.Gray, fontSize = 13.sp)
        }

        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                WarningSticker(Modifier.fillMaxWidth(0.92f).graphicsLayer { rotationZ = -2.5f })
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (Period.entries - Period.ALL).forEach { p ->
                    FilterChip(
                        selected = period == p,
                        onClick = { period = p },
                        label = { Text(p.label, fontWeight = if (period == p) FontWeight.Bold else FontWeight.Normal) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Ink,
                            selectedLabelColor = Yellow,
                        ),
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(period.title(), color = Ink, fontSize = 14.sp)
                    Text(won(spent), color = Ink, fontSize = 34.sp, fontWeight = FontWeight.Black)
                    if (earned > 0) Text("수입 ${won(earned)}", color = Ink, fontSize = 14.sp)
                }
            }
        }

        item {
            MapEntry(inPeriod, hasLocation) { ctx.startActivity(InvasionMapActivity.intent(ctx, period)) }
        }

        if (!hasListener || !hasOverlay || !hasNotif) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("외계인을 부르려면 권한이 필요해요", fontWeight = FontWeight.Bold, color = Ink)
                        PermissionRow(
                            "1. 알림 접근",
                            "카드·은행·페이 앱의 결제 알림을 읽어요",
                            hasListener,
                        ) { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                        PermissionRow(
                            "2. 다른 앱 위에 표시",
                            "결제 직후 외계인 화면을 바로 띄워요",
                            hasOverlay,
                        ) {
                            ctx.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                            )
                        }
                        if (Build.VERSION.SDK_INT >= 33) {
                            PermissionRow("3. 알림", "화면을 못 띄울 때 알림으로 알려요", hasNotif) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        if (!hasListener) {
                            Text(
                                "알림 접근이 회색으로 막혀 있으면: 설정 > 애플리케이션 > 외계인 가계부 > 오른쪽 위 ⋮ > '제한된 설정 허용'을 먼저 눌러주세요.",
                                fontSize = 12.sp,
                                color = Color.Gray,
                            )
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    val r = RecordStore.add(0, "", EntryType.EXPENSE, "manual")
                    ctx.startActivity(Invasion.intent(ctx, r.id, skipIntro = true))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("+ 직접 기록") }
        }

        if (pending.isNotEmpty()) {
            item {
                Text(
                    "🚨 도망친 기록 ${pending.size}개: 외계인이 아직 찾고 있어요",
                    fontWeight = FontWeight.Bold,
                    color = Expense,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(pending, key = { it.id }) { r ->
                RecordRow(
                    r,
                    onClick = { ctx.startActivity(Invasion.intent(ctx, r.id, skipIntro = true)) },
                    onLongClick = { deleteTarget = r },
                )
            }
        }

        item {
            Text("${period.label} 기록", fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(top = 8.dp))
        }
        if (done.isEmpty()) {
            item {
                Text(
                    if (records.isEmpty()) "아직 기록이 없어요. 카드로 결제하면 외계인이 찾아와요."
                    else "이 기간에는 기록이 없어요.",
                    color = Color.Gray,
                    fontSize = 14.sp,
                )
            }
        }
        items(done, key = { it.id }) { r ->
            RecordRow(
                r,
                onClick = { ctx.startActivity(Invasion.intent(ctx, r.id, skipIntro = true)) },
                onLongClick = { deleteTarget = r },
            )
        }
    }

    deleteTarget?.let { r ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("기록을 삭제할까요?") },
            text = { Text("${r.merchant.ifBlank { "이름 없음" }} ${won(r.amount)}") },
            confirmButton = {
                TextButton(onClick = { RecordStore.delete(r.id); deleteTarget = null }) { Text("삭제", color = Expense) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("취소") } },
        )
    }
}

enum class Period(val label: String) {
    MONTH("이번 달"), WEEK("최근 1주일"), TODAY("오늘"), ALL("전체");

    fun start(): Long {
        if (this == ALL) return 0L
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        when (this) {
            MONTH -> c.set(Calendar.DAY_OF_MONTH, 1)
            WEEK -> c.add(Calendar.DAY_OF_MONTH, -6) // 오늘 포함 7일
            TODAY, ALL -> {}
        }
        return c.timeInMillis
    }

    fun title(): String = when (this) {
        MONTH -> "${Calendar.getInstance().get(Calendar.MONTH) + 1}월 지출"
        WEEK -> "최근 1주일 지출"
        TODAY -> "오늘 지출"
        ALL -> "전체 지출"
    }
}

/** 외계인 침공지도로 가는 입구. 가장 많이 쓴 곳을 미리 보여준다. */
@Composable
private fun MapEntry(records: List<Record>, hasLocation: Boolean, onClick: () -> Unit) {
    val top = remember(records) { invasionZones(records).firstOrNull() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Ink)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("외계인 침공지도", color = Yellow, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text(
                when {
                    top != null -> "가장 많이 털린 곳: ${top.name}"
                    !hasLocation -> "위치를 허용하면 돈 쓴 곳이 지도에 찍혀요"
                    else -> "카드로 결제하면 그 자리가 지도에 찍혀요"
                },
                color = Color(0xFFD6D6D6),
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Alien(Modifier.size(48.dp))
    }
}

@Composable
private fun PermissionRow(title: String, desc: String, granted: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(desc, fontSize = 12.sp, color = Color.Gray)
        }
        if (granted) {
            Text("✅", fontSize = 20.sp)
        } else {
            FilledTonalButton(onClick = onClick) { Text("허용") }
        }
    }
}

private val dateFmt = SimpleDateFormat("M/d HH:mm", Locale.KOREA)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordRow(r: Record, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val cat = categoryOf(r.category)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (r.pending) Color(0xFFFFEBEB) else Color.White)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (r.pending) Color(0xFFFFD6D6) else Bg),
            contentAlignment = Alignment.Center,
        ) {
            Text(cat?.emoji ?: "👽", fontSize = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                r.merchant.ifBlank { "이름 없음" },
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${dateFmt.format(Date(r.time))} · ${cat?.label ?: "미분류 (탭해서 분류)"}",
                fontSize = 12.sp,
                color = if (r.pending) Expense else Color.Gray,
            )
        }
        Text(
            (if (r.type == EntryType.INCOME) "+" else "-") + won(r.amount),
            fontWeight = FontWeight.Bold,
            color = if (r.type == EntryType.INCOME) Income else Expense,
        )
    }
}
