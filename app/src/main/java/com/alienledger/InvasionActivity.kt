package com.alienledger

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Yellow = Color(0xFFFFD43B)
private val Ink = Color(0xFF1B1B1B)
private val Danger = Color(0xFFE5383B)

private val SLOGANS = listOf(
    "기록하면 오늘은 살려준다",
    "도망가면 바로 잡아먹힌다",
    "카테고리를 골라라, 지구인",
    "기록 안 한 돈은 외계인 간식",
)

class InvasionActivity : ComponentActivity() {
    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_SKIP_INTRO = "skip_intro"
    }

    private var recordId by mutableLongStateOf(-1L)
    private var skipIntro by mutableStateOf(false)
    private var escapeTries by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readIntent(intent)
        if (!skipIntro) vibrate()
        if (savedInstanceState == null) findPlace()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = tryEscape()
        })

        setContent {
            MaterialTheme {
                val records by RecordStore.records.collectAsState()
                val record = records.firstOrNull { it.id == recordId }
                if (record == null) {
                    LaunchedEffect(Unit) { finish() }
                } else {
                    key(record.id) {
                        InvasionScreen(
                            record = record,
                            skipIntro = skipIntro,
                            escapeTries = escapeTries,
                            onSave = { updated ->
                                RecordStore.update(updated)
                                Invasion.cancelNotification(this, updated.id)
                            },
                            onDone = { finish() },
                            onEscape = ::tryEscape,
                            onDelete = {
                                RecordStore.delete(record.id)
                                Invasion.cancelNotification(this, record.id)
                                finish()
                            },
                            onPlaceChange = { place ->
                                PlaceFinder.stop(record.id)
                                RecordStore.setPlace(record.id, place)
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
        escapeTries = 0
        if (!skipIntro) vibrate()
        findPlace()
    }

    private fun readIntent(i: Intent) {
        recordId = i.getLongExtra(EXTRA_ID, -1L)
        skipIntro = i.getBooleanExtra(EXTRA_SKIP_INTRO, false)
    }

    /** 결제로 뜬 화면에서만 위치를 찾는다. 직접 기록하거나 목록에서 다시 열었을 땐 결제한 자리가 아니다. */
    private fun findPlace() {
        if (!skipIntro) RecordStore.get(recordId)?.let { PlaceFinder.start(this, it) }
    }

    /** 첫 번째는 경고만, 두 번째에 진짜 도망. 기록은 미분류로 남아서 나중에 다시 고를 수 있다. */
    private fun tryEscape() {
        val r = RecordStore.get(recordId)
        if (r != null && r.pending && r.amount == 0L) {
            // 금액도 안 넣은 직접 기록은 버린다
            RecordStore.delete(r.id)
            finish()
        } else if (r == null || !r.pending || skipIntro || escapeTries >= 1) {
            finish()
        } else {
            escapeTries++
            vibrate(short = true)
        }
    }

    private fun vibrate(short: Boolean = false) {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        }
        val effect = if (short) VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE)
        else VibrationEffect.createWaveform(longArrayOf(0, 180, 90, 180, 90, 400), -1)
        runCatching { v.vibrate(effect) }
    }
}

private enum class Phase { INTRO, FORM, SAVED }

@Composable
private fun InvasionScreen(
    record: Record,
    skipIntro: Boolean,
    escapeTries: Int,
    onSave: (Record) -> Unit,
    onDone: () -> Unit,
    onEscape: () -> Unit,
    onDelete: () -> Unit,
    onPlaceChange: (Place?) -> Unit,
) {
    var phase by remember { mutableStateOf(if (skipIntro) Phase.FORM else Phase.INTRO) }
    LaunchedEffect(Unit) {
        if (phase == Phase.INTRO) {
            delay(3000) // 경고 멘트를 읽을 시간
            phase = Phase.FORM
        }
    }

    AnimatedContent(
        targetState = phase,
        transitionSpec = { (fadeIn(tween(250)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(150)) },
        label = "phase",
    ) { p ->
        when (p) {
            Phase.INTRO -> IntroScreen(record)
            Phase.FORM -> FormScreen(
                record = record,
                escapeTries = escapeTries,
                onSave = {
                    onSave(it)
                    phase = Phase.SAVED
                },
                onEscape = onEscape,
                onDelete = onDelete,
                onPlaceChange = onPlaceChange,
            )
            Phase.SAVED -> SavedScreen(onDone)
        }
    }
}

@Composable
private fun IntroScreen(record: Record) {
    val inf = rememberInfiniteTransition(label = "intro")
    val bob by inf.animateFloat(-14f, 14f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "bob")
    val flash by inf.animateFloat(0.25f, 1f, infiniteRepeatable(tween(260), RepeatMode.Reverse), label = "flash")
    val appear = remember { Animatable(0.2f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "⚠ 경고 ⚠",
                color = Danger.copy(alpha = flash),
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.height(16.dp))
            Alien(
                Modifier
                    .size(150.dp)
                    .scale(appear.value)
                    .graphicsLayer { translationY = bob },
                mood = AlienMood.ANGRY,
            )
            Spacer(Modifier.height(16.dp))
            Text("외계인 침공", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(6.dp))
            Text(
                "${won(record.amount)} ${if (record.type == EntryType.INCOME) "입금" else "결제"} 감지",
                color = AlienGreen,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            // 결제 확인 직후 경고 스티커가 "탁" 붙는다
            val warn = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                delay(600)
                warn.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f))
            }
            Spacer(Modifier.height(24.dp))
            WarningSticker(
                Modifier
                    .fillMaxWidth(0.86f)
                    .graphicsLayer {
                        alpha = warn.value.coerceIn(0f, 1f)
                        scaleX = 1.6f - 0.6f * warn.value
                        scaleY = 1.6f - 0.6f * warn.value
                        rotationZ = -3f
                    }
            )
        }
    }
}

@Composable
private fun FormScreen(
    record: Record,
    escapeTries: Int,
    onSave: (Record) -> Unit,
    onEscape: () -> Unit,
    onDelete: () -> Unit,
    onPlaceChange: (Place?) -> Unit,
) {
    var type by remember { mutableStateOf(record.type) }
    var amountText by remember { mutableStateOf(if (record.amount > 0) record.amount.toString() else "") }
    var merchant by remember { mutableStateOf(record.merchant) }
    var category by remember { mutableStateOf(record.category) }
    val categories = if (type == EntryType.EXPENSE) EXPENSE_CATEGORIES else INCOME_CATEGORIES
    val amount = amountText.filter(Char::isDigit).toLongOrNull() ?: 0L
    val canSave = amount > 0 && category != null && categories.any { it.key == category }

    // 도망 시도하면 화면이 흔들린다
    val shake = remember { Animatable(0f) }
    LaunchedEffect(escapeTries) {
        if (escapeTries > 0) {
            repeat(4) {
                shake.animateTo(14f, tween(45))
                shake.animateTo(-14f, tween(45))
            }
            shake.animateTo(0f, tween(45))
        }
    }

    var sloganIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2600)
            sloganIndex = (sloganIndex + 1) % SLOGANS.size
        }
    }
    val inf = rememberInfiniteTransition(label = "form")
    val wobble by inf.animateFloat(-6f, 6f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "wobble")
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2800); blink = true; delay(140); blink = false
        }
    }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationX = shake.value }
            .background(Color.White)
            .navigationBarsPadding()
            .imePadding()
    ) {
        // 노란 침공 배너 (상태바까지 노랗게)
        Box(
            Modifier
                .fillMaxWidth()
                .background(Yellow)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Alien(
                    Modifier
                        .size(76.dp)
                        .rotate(wobble),
                    mood = if (escapeTries > 0) AlienMood.ANGRY else AlienMood.HUNGRY,
                    blink = blink,
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        if (escapeTries > 0) "도망치면 진짜 잡아먹는다!" else "외계인 침공 중",
                        color = if (escapeTries > 0) Danger else Ink,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    AnimatedContent(SLOGANS[sloganIndex], label = "slogan") { s ->
                        Text(s, color = Ink, fontWeight = FontWeight.Black, fontSize = 24.sp, lineHeight = 30.sp)
                    }
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            // 지출 / 수입
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF1F1F1))
                    .padding(4.dp)
            ) {
                listOf(EntryType.EXPENSE to "지출", EntryType.INCOME to "수입").forEach { (t, label) ->
                    val sel = type == t
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) Color.White else Color.Transparent)
                            .clickable {
                                if (type != t) {
                                    type = t; category = null
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 8.dp)
                    ) {
                        Text(label, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, color = Ink)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it.filter(Char::isDigit).take(10) },
                label = { Text("금액") },
                suffix = { Text("원") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = LocalTextStyle.current.copy(fontSize = 28.sp, fontWeight = FontWeight.Black),
                modifier = Modifier.fillMaxWidth(),
            )
            if (amount > 0) {
                Text(won(amount), color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it.take(40) },
                label = { Text(if (type == EntryType.EXPENSE) "어디서 썼나요" else "어디서 들어왔나요") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (type == EntryType.EXPENSE) PlaceLine(record, onPlaceChange)

            Spacer(Modifier.height(20.dp))
            Text("카테고리를 골라야 살아남는다", fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                userScrollEnabled = false,
                modifier = Modifier.heightIn(max = 400.dp),
            ) {
                items(categories, key = { it.key }) { c ->
                    val sel = category == c.key
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) Yellow else Color(0xFFF6F6F6))
                            .border(2.dp, if (sel) Ink else Color.Transparent, RoundedCornerShape(14.dp))
                            .clickable { category = c.key }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(c.emoji, fontSize = 26.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(c.label, fontSize = 13.sp, color = Ink, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }

            if (!record.pending) {
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { confirmDelete = true }) { Text("이 기록 삭제", color = Danger) }
            }
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Button(
                onClick = {
                    onSave(record.copy(amount = amount, merchant = merchant.trim(), type = type, category = category))
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Yellow),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text(if (record.pending) "기록하고 살아남기 🛸" else "수정 완료", fontSize = 18.sp, fontWeight = FontWeight.Black)
            }
            TextButton(onClick = onEscape, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(
                    when {
                        !record.pending -> "닫기"
                        escapeTries > 0 -> "그래도 도망가기 (나중에 분류)"
                        else -> "도망가기"
                    },
                    color = Color.Gray,
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("기록을 삭제할까요?") },
            text = { Text("${record.merchant.ifBlank { "이름 없음" }} ${won(record.amount)}") },
            confirmButton = { TextButton(onClick = onDelete) { Text("삭제", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}

/** 이 결제가 침공지도에 찍혔는지 알려준다. 위치를 찾은 적이 없으면(권한 없음 등) 아무 말도 하지 않는다. */
@Composable
private fun PlaceLine(record: Record, onPlaceChange: (Place?) -> Unit) {
    val searches by PlaceFinder.searches.collectAsState()
    var removed by remember { mutableStateOf<Place?>(null) }
    val place = record.place
    val text = when {
        place != null -> "📍 침공지도에 찍혔어요"
        removed != null -> "침공지도에서 뺐어요"
        searches[record.id] == PlaceSearch.RUNNING -> "📍 결제한 곳을 찾는 중…"
        searches[record.id] == PlaceSearch.FAILED -> "위치를 못 찾아서 침공지도에는 안 찍혀요"
        else -> return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp),
    ) {
        Text(text, color = Color.Gray, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (place != null) {
            TextButton(onClick = { removed = place; onPlaceChange(null) }) { Text("지도에서 빼기", color = Ink, fontSize = 13.sp) }
        } else if (removed != null) {
            TextButton(onClick = { onPlaceChange(removed); removed = null }) { Text("되돌리기", color = Ink, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun SavedScreen(onDone: () -> Unit) {
    val fly = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        scope.launch { fly.animateTo(-900f, tween(1100, delayMillis = 350, easing = FastOutLinearInEasing)) }
        delay(1500)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Yellow).systemBarsPadding(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Alien(
                Modifier
                    .size(160.dp)
                    .graphicsLayer { translationY = fly.value },
                mood = AlienMood.HAPPY,
            )
            Spacer(Modifier.height(24.dp))
            Text("살아남았다!", fontSize = 34.sp, fontWeight = FontWeight.Black, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text("외계인이 만족하고 돌아갑니다", fontSize = 16.sp, color = Ink, textAlign = TextAlign.Center)
        }
    }
}

/** "외계인 침공시 ○○ 사람이 먼저 잡아먹힌다" 노란 경고 스티커 */
@Composable
fun WarningSticker(modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val alienSize = maxWidth * 0.38f
        val u = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth / 10).toSp() }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Yellow)
                .border(4.dp, Ink, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "외계인 침공 시",
                color = Ink,
                fontSize = u * 1.0f,
                lineHeight = u * 1.15f,
                letterSpacing = u * 0.04f,
                fontWeight = FontWeight.Black,
            )
            Text(
                "돈 많이 쓴 사람이",
                color = Danger,
                fontSize = u * 0.98f,
                lineHeight = u * 1.15f,
                fontWeight = FontWeight.Black,
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Alien(Modifier.size(alienSize).offset(x = 6.dp), mood = AlienMood.HUNGRY)
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "먼저 잡아",
                        color = Ink,
                        fontSize = u * 1.15f,
                        lineHeight = u * 1.25f,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        "먹힌다",
                        color = Ink,
                        fontSize = u * 1.75f,
                        lineHeight = u * 1.85f,
                        fontWeight = FontWeight.Black,
                    )
                }
            }
        }
    }
}
