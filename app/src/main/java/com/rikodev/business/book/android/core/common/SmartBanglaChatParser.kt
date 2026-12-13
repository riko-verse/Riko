package com.rikodev.business.book.android.core.common

/**
 * Deterministic 100% on-device Bangla / Banglish chat order parser (spec §5.3).
 * Zero network calls, zero AI token cost. Never auto-saves without visual UI review.
 */
data class ParsedChatOrder(
    val recipientName: String = "",
    val recipientPhone: String = "",
    val recipientAddress: String = "",
    val itemDescription: String = "",
    val codAmountPoisha: Long? = null,
    val advanceAmountPoisha: Long? = null,
    val note: String = "",
) {
    val hasAnyField: Boolean
        get() = recipientName.isNotBlank() ||
            recipientPhone.isNotBlank() ||
            recipientAddress.isNotBlank() ||
            itemDescription.isNotBlank() ||
            codAmountPoisha != null ||
            advanceAmountPoisha != null
}

object SmartBanglaChatParser {
    private val PHONE_CANDIDATE = Regex("(?:\\+?88)?[\\s\\-.]*0[\\s\\-.]*1[\\s\\-.]*[3-9](?:[\\s\\-.]*\\d){8}")

    private val NAME_PREFIX = Regex("^(?i)(?:customer\\s*name|recipient|customer|name|কাস্টমারের\\s*নাম|ক্রেতার\\s*নাম|ক্রেতা|নাম)\\s*[:\\-–]\\s*(.+)$")
    private val ADDR_PREFIX = Regex("^(?i)(?:delivery\\s*address|full\\s*address|address|location|ডেলিভারি\\s*ঠিকানা|পুরো\\s*ঠিকানা|ঠিকানা|লোকেশন|বাসা)\\s*[:\\-–]\\s*(.+)$")
    private val ITEM_PREFIX = Regex("^(?i)(?:product|items?|order|পণ্য|আইটেম|অর্ডার|মাল)\\s*[:\\-–]\\s*(.+)$")
    private val NOTE_PREFIX = Regex("^(?i)(?:note|remarks?|নোট|মন্তব্য)\\s*[:\\-–]\\s*(.+)$")
    private val PHONE_PREFIX = Regex("^(?i)(?:mobile|phone|cell|contact|মোবাইল|ফোন|নাম্বার|নম্বর)\\s*[:\\-–]?\\s*(.*)$")

    // Advance patterns: "Advance 500", "৫০০ টাকা অ্যাডভান্স", "অ্যাডভান্স: 500 tk"
    private val ADV_KEY_FIRST = Regex("(?i)(?:advance|adv|অ্যাডভান্স|এডভান্স|বিকাশ\\s*জমা|অগ্রিম)\\s*[:\\-–=]?\\s*(?:৳|tk\\.?|taka|টাকা)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")
    private val ADV_NUM_FIRST = Regex("(?i)([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:৳|tk\\.?|taka|টাকা)?\\s*(?:advance|adv|অ্যাডভান্স|এডভান্স|অগ্রিম)")

    // Explicit COD patterns
    private val COD_KEY_FIRST = Regex("(?i)(?:cod|cash\\s*on\\s*delivery|সিওডি|ক্যাশ\\s*অন)\\s*[:\\-–=]?\\s*(?:৳|tk\\.?|taka|টাকা)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")
    private val COD_NUM_FIRST = Regex("(?i)([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:৳|tk\\.?|taka|টাকা)?\\s*(?:cod|সিওডি)")

    // General total / price patterns
    private val PRICE_KEY_FIRST = Regex("(?i)(?:total|price|bill|amount|দাম|মূল্য|মোট|বিল)\\s*[:\\-–=]?\\s*(?:৳|tk\\.?|taka|টাকা)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")
    private val PRICE_CURRENCY_SUFFIX = Regex("(?i)(?:৳\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?))|(?:([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:tk\\b|taka\\b|টাকা))")

    private val GEO_KEYWORDS = listOf(
        "ঢাকা", "চট্টগ্রাম", "সিলেট", "রাজশাহী", "খুলনা", "বরিশাল", "রংপুর", "ময়মনসিংহ", "কুমিল্লা",
        "গাজীপুর", "নারায়ণগঞ্জ", "ঠাকুরগাঁও", "বগুড়া", "যশোর", "কক্সবাজার", "মিরপুর", "উত্তরা", "ধানমন্ডি",
        "গুলশান", "বনানী", "মোহাম্মদপুর", "যাত্রাবাড়ী", "সাভার", "সদর", "থানা", "জেলা", "উপজেলা", "ইউনিয়ন",
        "রোড", "বাসা", "হাউজ", "ফ্ল্যাট", "বাজার", "মোড়", "গ্রাম", "পোস্ট",
        "dhaka", "chattogram", "chittagong", "sylhet", "rajshahi", "khulna", "barishal", "rangpur",
        "gazipur", "narayanganj", "thakurgaon", "bogura", "comilla", "mirpur", "uttara", "dhanmondi",
        "gulshan", "banani", "mohammadpur", "savar", "sadar", "thana", "zilla", "upazila",
        "road", "house", "flat", "sector", "block", "bazar", "market", "village",
    )

    private val QTY_HINTS = Regex("(?i)\\b(\\d+\\s*(?:pcs?|pieces?|sets?|box|pair|টি|টা|পিস|সেট|বক্স|জোড়া))\\b")

    fun parse(rawInput: String): ParsedChatOrder {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ParsedChatOrder()

        val latinAll = Digits.toLatin(trimmed)

        // 1. Extract first valid 11-digit BD mobile phone
        val phoneMatch = PHONE_CANDIDATE.find(latinAll)
        val extractedPhone = phoneMatch?.value
            ?.let { Phones.normalize(it) }
            ?.takeIf { Phones.isValidBdMobile(it) }
            .orEmpty()

        // 2. Extract amounts (Advance, Explicit COD, General Total/Price)
        val advancePoisha = findAmount(ADV_KEY_FIRST, latinAll) ?: findAmount(ADV_NUM_FIRST, latinAll)
        val explicitCodPoisha = findAmount(COD_KEY_FIRST, latinAll) ?: findAmount(COD_NUM_FIRST, latinAll)

        // Strip advance & explicit COD substrings before searching generic price so we don't double-match advance as total
        val strippedForPrice = latinAll
            .replace(ADV_KEY_FIRST, " ")
            .replace(ADV_NUM_FIRST, " ")
            .replace(COD_KEY_FIRST, " ")
            .replace(COD_NUM_FIRST, " ")
            .let { if (phoneMatch != null) it.replace(phoneMatch.value, " ") else it }

        val genericPricePoisha = findAmount(PRICE_KEY_FIRST, strippedForPrice)
            ?: findCurrencyAmount(strippedForPrice)

        val resolvedCodPoisha: Long? = when {
            explicitCodPoisha != null -> explicitCodPoisha
            genericPricePoisha != null && advancePoisha != null -> (genericPricePoisha - advancePoisha).coerceAtLeast(0L)
            genericPricePoisha != null -> genericPricePoisha
            else -> null
        }

        // 3. Line-by-line classification for Name, Address, Item, Note
        var labeledName = ""
        var labeledAddress = ""
        var labeledItem = ""
        var labeledNote = ""
        val unlabeledLines = mutableListOf<String>()

        trimmed.lines()
            .map { it.trim().trim(',', ';', '•', '-', '*') }
            .filter { it.isNotEmpty() }
            .forEach { origLine ->
                val lineLatin = Digits.toLatin(origLine)

                NAME_PREFIX.find(origLine)?.let {
                    if (labeledName.isEmpty()) labeledName = cleanField(it.groupValues[1], extractedPhone)
                    return@forEach
                }
                ADDR_PREFIX.find(origLine)?.let {
                    if (labeledAddress.isEmpty()) labeledAddress = cleanField(it.groupValues[1], extractedPhone)
                    return@forEach
                }
                ITEM_PREFIX.find(origLine)?.let {
                    if (labeledItem.isEmpty()) labeledItem = it.groupValues[1].trim()
                    return@forEach
                }
                NOTE_PREFIX.find(origLine)?.let {
                    if (labeledNote.isEmpty()) labeledNote = it.groupValues[1].trim()
                    return@forEach
                }
                if (PHONE_PREFIX.matches(lineLatin)) {
                    return@forEach
                }

                // Strip matched phone from line; skip lines that are pure phone or pure money line
                val withoutPhone = PHONE_CANDIDATE.replace(lineLatin, " ").trim().trim(',', '-', ':')
                if (withoutPhone.isEmpty()) return@forEach
                if (isPureMoneyLine(withoutPhone)) return@forEach

                // Keep original script (Bangla/Latin) with phone removed
                val cleanedOrig = stripPhoneFromOriginal(origLine).trim().trim(',', '-', ':').trim()
                if (cleanedOrig.isNotEmpty()) {
                    unlabeledLines += cleanedOrig
                }
            }

        // 4. Heuristics for unlabeled lines
        val remaining = unlabeledLines.toMutableList()

        if (labeledAddress.isEmpty() && remaining.isNotEmpty()) {
            val geoCandidates = remaining.filter { line ->
                val lower = line.lowercase()
                GEO_KEYWORDS.any { kw -> lower.contains(kw) } || line.count { it == ',' } >= 2
            }
            val bestGeo = geoCandidates.maxByOrNull { it.length }
            if (bestGeo != null) {
                labeledAddress = bestGeo
                remaining.remove(bestGeo)
            }
        }

        if (labeledItem.isEmpty() && remaining.isNotEmpty()) {
            val itemCandidate = remaining.firstOrNull { line ->
                QTY_HINTS.containsMatchIn(Digits.toLatin(line))
            }
            if (itemCandidate != null && (remaining.size > 1 || labeledName.isNotEmpty())) {
                labeledItem = itemCandidate
                remaining.remove(itemCandidate)
            }
        }

        if (labeledName.isEmpty() && remaining.isNotEmpty()) {
            labeledName = remaining.removeAt(0)
        }

        if (labeledAddress.isEmpty() && remaining.isNotEmpty()) {
            val longest = remaining.maxByOrNull { it.length }!!
            labeledAddress = longest
            remaining.remove(longest)
        }

        if (labeledItem.isEmpty() && remaining.isNotEmpty()) {
            labeledItem = remaining.joinToString(", ")
        }

        return ParsedChatOrder(
            recipientName = labeledName.take(100),
            recipientPhone = extractedPhone,
            recipientAddress = labeledAddress.take(250),
            itemDescription = labeledItem,
            codAmountPoisha = resolvedCodPoisha,
            advanceAmountPoisha = advancePoisha,
            note = labeledNote,
        )
    }

    private fun findAmount(regex: Regex, text: String): Long? =
        regex.find(text)?.groupValues?.getOrNull(1)?.let { Money.parse(it) }

    private fun findCurrencyAmount(text: String): Long? {
        val m = PRICE_CURRENCY_SUFFIX.find(text) ?: return null
        val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
        return Money.parse(raw)
    }

    private fun isPureMoneyLine(latinLine: String): Boolean {
        val stripped = latinLine
            .replace(ADV_KEY_FIRST, "")
            .replace(ADV_NUM_FIRST, "")
            .replace(COD_KEY_FIRST, "")
            .replace(COD_NUM_FIRST, "")
            .replace(PRICE_KEY_FIRST, "")
            .replace(PRICE_CURRENCY_SUFFIX, "")
            .replace(Regex("(?i)\\b(cod|advance|adv|total|price|bill|tk|taka|টাকা|সিওডি|অ্যাডভান্স|এডভান্স|দাম|মোট|বিল)\\b"), "")
            .replace(Regex("[0-9৳,.:\\-–=+\\s]"), "")
        return stripped.isEmpty()
    }

    private fun stripPhoneFromOriginal(orig: String): String {
        // Match phone even when original line has Bengali digits ०-९
        val bengaliAwarePhone = Regex("(?:\\+?[8৮]{2})?[\\s\\-.]*[0০][\\s\\-.]*[1১][\\s\\-.]*[3-9৩-৯](?:[\\s\\-.]*[0-9০-৯]){8}")
        return bengaliAwarePhone.replace(orig, "").trim()
    }

    private fun cleanField(value: String, phone: String): String {
        var out = stripPhoneFromOriginal(value)
        if (phone.isNotEmpty()) out = out.replace(phone, "")
        return out.trim().trim(',', '-', ':').trim()
    }
}
