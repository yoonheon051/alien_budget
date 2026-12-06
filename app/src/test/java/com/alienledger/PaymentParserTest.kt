package com.alienledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentParserTest {
    @Test fun cardSms() {
        val p = PaymentParser.parse(
            "com.samsung.android.messaging",
            "KB국민카드",
            "[Web발신]\nKB국민카드1234승인\n홍*동님\n600원 일시불\n12/06 14:31\n멜론플랫폼\n누적1,234,500원"
        )!!
        assertEquals(600L, p.amount)
        assertEquals("멜론플랫폼", p.merchant)
        assertTrue(!p.income)
    }

    @Test fun cardAppOneLine() {
        val p = PaymentParser.parse("com.kbcard.cxh.appcard", "결제 승인", "12,500원 일시불 | 12/06 08:10 스타벅스 강남점")!!
        assertEquals(12500L, p.amount)
        assertEquals("스타벅스 강남점", p.merchant.replace("|", "").trim())
    }

    @Test fun payApp() {
        val p = PaymentParser.parse("com.samsung.android.spay", "결제 완료", "GS25 역삼점\n3,200원")!!
        assertEquals(3200L, p.amount)
        assertEquals("GS25 역삼점", p.merchant)
    }

    @Test fun deposit() {
        val p = PaymentParser.parse("viva.republica.toss", "입금 50,000원", "김지구님이 보냄")!!
        assertEquals(50000L, p.amount)
        assertTrue(p.income)
    }

    @Test fun rejectsCancelAndAds() {
        assertNull(PaymentParser.parse("com.kbcard.cxh.appcard", "승인 취소", "600원 취소되었습니다"))
        assertNull(PaymentParser.parse("com.shop", "이벤트", "결제 시 3,000원 할인 쿠폰"))
    }

    @Test fun rejectsFriendChat() {
        assertNull(PaymentParser.parse("com.kakao.talk", "친구", "아까 5000원 결제했어"))
    }
}
