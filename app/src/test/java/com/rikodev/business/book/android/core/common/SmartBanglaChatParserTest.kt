package com.rikodev.business.book.android.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartBanglaChatParserTest {

    @Test
    fun `parses labeled bangla whatsapp order with bengali digits and subtracts advance from total`() {
        val raw = """
            নাম: মোঃ তানভীর হোসেন
            মোবাইল: ০১৯১১-২২৩৩৪৪
            ঠিকানা: বাসা ২৪, রোড ২, ঠাকুরগাঁও সদর
            পণ্য: আনারস ঝাড়বাতি ১ পিস
            মোট: ৭০০০ টাকা
            অ্যাডভান্স: ২০০ টাকা
            নোট: বিকাল ৫টার আগে ডেলিভারি
        """.trimIndent()

        val parsed = SmartBanglaChatParser.parse(raw)
        assertEquals("মোঃ তানভীর হোসেন", parsed.recipientName)
        assertEquals("01911223344", parsed.recipientPhone)
        assertEquals("বাসা ২৪, রোড ২, ঠাকুরগাঁও সদর", parsed.recipientAddress)
        assertEquals("আনারস ঝাড়বাতি ১ পিস", parsed.itemDescription)
        assertEquals(680_000L, parsed.codAmountPoisha) // 7000 - 200 = 6800 BDT
        assertEquals(20_000L, parsed.advanceAmountPoisha) // 200 BDT
        assertEquals("বিকাল ৫টার আগে ডেলিভারি", parsed.note)
    }

    @Test
    fun `parses messy unlabeled banglish facebook chat order`() {
        val raw = """
            Rahim Uddin
            +880 1712 345678
            Crown Light 2 pcs
            House 12, Road 4, Mirpur 10, Dhaka
            COD 4500 tk
        """.trimIndent()

        val parsed = SmartBanglaChatParser.parse(raw)
        assertEquals("Rahim Uddin", parsed.recipientName)
        assertEquals("01712345678", parsed.recipientPhone)
        assertEquals("House 12, Road 4, Mirpur 10, Dhaka", parsed.recipientAddress)
        assertEquals("Crown Light 2 pcs", parsed.itemDescription)
        assertEquals(450_000L, parsed.codAmountPoisha)
    }

    @Test
    fun `keeps explicit cod intact when both cod and advance are present`() {
        val raw = """
            Name: Sumon Mia
            01819001122
            Sadar Bazar, Bogura
            COD: 6800, Advance: 500
        """.trimIndent()

        val parsed = SmartBanglaChatParser.parse(raw)
        assertEquals("01819001122", parsed.recipientPhone)
        assertEquals(680_000L, parsed.codAmountPoisha)
        assertEquals(50_000L, parsed.advanceAmountPoisha)
    }
}
