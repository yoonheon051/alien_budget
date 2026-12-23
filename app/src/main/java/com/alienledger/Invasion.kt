package com.alienledger

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class AlienApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RecordStore.init(this)
        Invasion.createChannel(this)
        // 설정 파일을 만들어 둔다. 백업할 파일이 하나도 없으면 백업을 건너뛰어서, 결제 기록이 든 예전 클라우드 백업이 안 지워진다
        Prefs.setEnabled(this, Prefs.enabled(this))
    }
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun enabled(c: Context) = sp(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()
}

object Permissions {
    fun notificationAccess(c: Context): Boolean {
        val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(c, PaymentListenerService::class.java)
        return flat.split(":").any { ComponentName.unflattenFromString(it) == me }
    }

    fun overlay(c: Context) = Settings.canDrawOverlays(c)

    fun postNotifications(c: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** "대략적인 위치"(약 2km 오차)로는 어느 가게인지 알 수 없어서 정확한 위치만 인정한다. */
    fun location(c: Context) =
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
}

object Invasion {
    private const val CHANNEL = "invasion"

    fun createChannel(c: Context) {
        val ch = NotificationChannel(CHANNEL, "외계인 침공", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "결제가 감지되면 외계인이 나타나요"
        }
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun intent(c: Context, recordId: Long, skipIntro: Boolean = false) =
        Intent(c, InvasionActivity::class.java).apply {
            putExtra(InvasionActivity.EXTRA_ID, recordId)
            putExtra(InvasionActivity.EXTRA_SKIP_INTRO, skipIntro)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

    /**
     * 백그라운드에서 화면을 바로 띄우려면 "다른 앱 위에 표시" 권한이 필요하다.
     * 없으면 전체화면 알림으로 대신한다(화면이 꺼져 있을 때만 전체화면, 아니면 헤드업 알림).
     */
    fun launch(c: Context, recordId: Long) {
        val i = intent(c, recordId)
        if (Permissions.overlay(c)) {
            runCatching { c.startActivity(i); return }
        }
        notify(c, recordId, i)
    }

    private fun notify(c: Context, recordId: Long, i: Intent) {
        if (!Permissions.postNotifications(c)) return
        val r = RecordStore.get(recordId)
        val pi = PendingIntent.getActivity(
            c, recordId.toInt(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_alien)
            .setContentTitle("👽 외계인 침공! ${r?.amount?.let(::won) ?: ""}")
            .setContentText("지금 기록하지 않으면 잡아먹혀요")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(c).notify(recordId.toInt(), n)
        } catch (_: SecurityException) {
        }
    }

    fun cancelNotification(c: Context, recordId: Long) {
        NotificationManagerCompat.from(c).cancel(recordId.toInt())
    }
}

fun won(amount: Long): String = "%,d원".format(amount)
