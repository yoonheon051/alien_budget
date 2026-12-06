package com.alienledger

data class ParsedPayment(val amount: Long, val merchant: String, val income: Boolean)

/**
 * 카드사·은행·페이 앱 알림 문구에서 금액과 가맹점을 뽑아낸다.
 * 알림 형식이 회사마다 달라서 휴리스틱이다. 가맹점은 기록 화면에서 고칠 수 있다.
 */
object PaymentParser {
    private val amountRegex = Regex("""(\d{1,3}(?:,\d{3})+|\d+)\s*원""")
    private val timeRegex = Regex("""\d{1,2}:\d{2}""")
    private val dateRegex = Regex("""\d{1,2}[/.-]\d{1,2}""")

    private val payKeywords = listOf("승인", "결제", "사용", "출금", "일시불", "할부", "체크카드")
    private val incomeKeywords = listOf("입금")
    private val rejectKeywords = listOf(
        "취소", "거절", "실패", "광고", "이벤트", "혜택", "쿠폰", "한도", "예정", "청구", "명세서", "납부안내"
    )
    private val financeHint = Regex("카드|은행|뱅크|페이|Pay|pay|bank|Bank|card|Card")
    private val messengerPkgs = setOf(
        "com.kakao.talk",
        "com.samsung.android.messaging",
        "com.google.android.apps.messaging",
    )
    private val stopWords = listOf(
        "[Web발신]", "Web발신", "승인", "일시불", "누적", "잔액", "결제", "완료", "체크", "사용",
        "출금", "입금", "할부", "개월", "알림", "금액", "님",
    )

    fun parse(pkg: String, title: String, text: String): ParsedPayment? {
        val full = "$title\n$text"
        if (rejectKeywords.any { full.contains(it) }) return null
        val income = incomeKeywords.any { full.contains(it) }
        val pay = payKeywords.any { full.contains(it) }
        if (!income && !pay) return null
        // 메신저·문자 앱은 카드사/은행 발신일 때만
        if (pkg in messengerPkgs && !financeHint.containsMatchIn(title + text.take(40))) return null

        val m = amountRegex.find(full) ?: return null
        val amount = m.groupValues[1].replace(",", "").toLongOrNull() ?: return null
        if (amount <= 0 || amount > 100_000_000) return null
        return ParsedPayment(amount, guessMerchant(title, text), income && !pay)
    }

    fun guessMerchant(title: String, text: String): String {
        // 1) 카드 문자: "... 12/06 14:31 가맹점명 누적 ..." → 시간 뒤가 가맹점
        timeRegex.find(text)?.let { t ->
            val after = text.substring(t.range.last + 1)
                .substringBefore("\n").substringBefore("누적").substringBefore("잔액")
                .let(::clean)
            if (after.length >= 2) return after
            val nextLine = text.substring(t.range.last + 1).lines().drop(1).map(::clean)
                .firstOrNull { it.length >= 2 }
            if (nextLine != null) return nextLine
        }
        // 2) 줄 단위로 금액·날짜·키워드를 지우고 남는 마지막 줄
        val candidate = text.lines().map(::clean).filter { it.length in 2..30 }.lastOrNull()
        if (candidate != null) return candidate
        // 3) 제목
        val t = clean(title)
        return if (t.length >= 2) t else ""
    }

    private fun clean(s: String): String {
        var r = s
        r = amountRegex.replace(r, " ")
        r = timeRegex.replace(r, " ")
        r = dateRegex.replace(r, " ")
        r = Regex("""\[[^\]]*]""").replace(r, " ")
        r = Regex("""\S*\*\S*""").replace(r, " ") // 홍*동 같은 마스킹 이름
        r = Regex("""\d{4,}""").replace(r, " ") // 카드번호 뒷자리 등
        stopWords.forEach { r = r.replace(it, " ") }
        return r.replace(Regex("""\s+"""), " ").trim().trim(',', '.', '-', '/', '(', ')')
    }
}
