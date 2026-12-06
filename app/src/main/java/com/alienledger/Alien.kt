package com.alienledger

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

enum class AlienMood { ANGRY, HUNGRY, HAPPY }

val AlienGreen = Color(0xFF7BD86B)

/** 외계인 그림 (res/drawable-nodpi/alien_ufo.png). mood·blink는 호출부 호환용으로만 남겨둠. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun Alien(modifier: Modifier, mood: AlienMood = AlienMood.HUNGRY, blink: Boolean = false) {
    Image(
        painter = painterResource(R.drawable.alien_ufo),
        contentDescription = "외계인",
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}
