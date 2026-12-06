package com.alienledger

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** 다른 앱의 결제 알림을 듣고 있다가 외계인을 보낸다. */
class PaymentListenerService : NotificationListenerService() {

    private val recent = ArrayDeque<Pair<String, Long>>()

    override fun onCreate() {
        super.onCreate()
        RecordStore.init(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        if (!Prefs.enabled(this)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val parsed = PaymentParser.parse(sbn.packageName, title, text) ?: return
        if (isDuplicate("${parsed.amount}|${parsed.merchant}")) return

        val record = RecordStore.add(
            amount = parsed.amount,
            merchant = parsed.merchant,
            type = if (parsed.income) EntryType.INCOME else EntryType.EXPENSE,
            source = sbn.packageName,
        )
        Invasion.launch(this, record.id)
    }

    /** 같은 결제를 카드사 앱 + 문자 + 페이 앱이 각각 알려주는 경우를 거른다 (90초). */
    @Synchronized
    private fun isDuplicate(key: String): Boolean {
        val now = System.currentTimeMillis()
        while (recent.isNotEmpty() && now - recent.first().second > 90_000) recent.removeFirst()
        val amountKey = key.substringBefore("|")
        if (recent.any { it.first.substringBefore("|") == amountKey }) return true
        recent.addLast(key to now)
        return false
    }
}
