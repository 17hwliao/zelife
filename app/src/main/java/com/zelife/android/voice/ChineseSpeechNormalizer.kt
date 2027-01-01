package com.zelife.android.voice

/**
 * Normalizes Chinese spoken ASR transcripts (which often contain Chinese numerals,
 * colloquial money phrases like "三十八块五", and spoken clock times like "八点半" / "三点一刻"
 * / "十一点二十") into clean structured Arabic numerals so offline rule-based command parsing
 * succeeds for 90%+ daily commands without needing any cloud LLM calibration.
 */
object ChineseSpeechNormalizer {

    private val digitMap = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '俩' to 2,
        '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )

    private const val CN_NUM_CHARS = "零〇一二两三四五六七八九十百千万"

    fun normalize(raw: String): String {
        var s = raw.trim()
            .replace(Regex("""^[呃嗯啊哦那个就是麻烦]+[\s，,]*"""), "")
            .replace("半小时后", "30分钟后")
            .replace("半个小时后", "30分钟后")
            .replace("一刻钟后", "15分钟后")

        s = Regex("""([$CN_NUM_CHARS]+)点([零〇一二三四五六七八九]+)元""").replace(s) { m ->
            val whole = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            "$whole." + m.groupValues[2].map { c -> digitMap.getValue(c) }.joinToString("") + "元"
        }
        // 1. Spoken money with decimal Jiao: "三十八块五" / "三块零五" / "十八元八" / "两块半"
        s = Regex("""([$CN_NUM_CHARS]+)[块元]([零〇一二两三四五六七八九]|半)(?![十百千万点分月日号])""").replace(s) { m ->
            val yuan = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            val tail = m.groupValues[2]
            when (tail) {
                "半" -> "${yuan}.5元"
                "零", "〇" -> "${yuan}元"
                else -> {
                    val jiao = digitMap[tail[0]] ?: return@replace m.value
                    "${yuan}.${jiao}元"
                }
            }
        }
        // "三块零五分" / "三元零五" -> "3.05元"
        s = Regex("""(\d+)元([一二三四五六七八九])分?""").replace(s) { m ->
            val fen = digitMap[m.groupValues[2][0]] ?: return@replace m.value
            "${m.groupValues[1]}.0${fen}元"
        }

        // 2. Spoken integer money: "两百五十块" / "一万两千五百元"
        s = Regex("""([$CN_NUM_CHARS]+)(块|元)""").replace(s) { m ->
            val yuan = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            "${yuan}元"
        }

        // 3. Spoken dates: "十二月八号" / "十二月二十五日"
        s = Regex("""([$CN_NUM_CHARS]+)月([$CN_NUM_CHARS]+)([日号])""").replace(s) { m ->
            val mon = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            val day = parseChineseInt(m.groupValues[2]) ?: return@replace m.value
            "${mon}月${day}日"
        }

        // 4. Relative spoken durations: "十五分钟后" / "两个小时后" / "三小时后"
        s = Regex("""([$CN_NUM_CHARS]+)\s*分钟后""").replace(s) { m ->
            val mins = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            "${mins}分钟后"
        }
        s = Regex("""([$CN_NUM_CHARS]+)\s*(?:个)?小时后""").replace(s) { m ->
            val hrs = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            "${hrs}小时后"
        }

        s = s.replace(Regex("调成|调到|改成|设成|设置为"), "改为")
        s = Regex("""([$CN_NUM_CHARS\d]+)个半小时""").replace(s) { m ->
            val whole = parseIntOrChinese(m.groupValues[1]) ?: return@replace m.value
            "${whole}.5小时"
        }
        s = Regex("""([$CN_NUM_CHARS\d]+)小时半""").replace(s) { m ->
            val whole = parseIntOrChinese(m.groupValues[1]) ?: return@replace m.value
            "${whole}.5小时"
        }
        s = s.replace("半小时", "30分钟").replace("半个小时", "30分钟")
        s = Regex("""([$CN_NUM_CHARS\d]+)点([零〇一二三四五六七八九]+)(?=公里|小时|杯|元|千克|公斤)""").replace(s) { m ->
            val whole = parseIntOrChinese(m.groupValues[1]) ?: return@replace m.value
            "$whole." + m.groupValues[2].map { digitMap.getValue(it) }.joinToString("")
        }
        s = Regex("""([$CN_NUM_CHARS]+)(?:个)?(?=次|公里|千米|小时|分钟|杯|页|天|公斤|千克|步|毫升|组|遍)""").replace(s) {
            parseChineseInt(it.groupValues[1])?.toString() ?: it.value
        }
        s = Regex("""(预算|余额|改为|设为|转账|转了|转入|转出|花了|收入|支出)([$CN_NUM_CHARS]+)""").replace(s) {
            it.groupValues[1] + (parseChineseInt(it.groupValues[2])?.toString() ?: it.groupValues[2])
        }

        // 5. Spoken clock times:
        // "三点一刻" -> "3点15分", "三点三刻" -> "3点45分"
        s = Regex("""([$CN_NUM_CHARS\d]+)点([一三])刻""").replace(s) { m ->
            val h = parseIntOrChinese(m.groupValues[1]) ?: return@replace m.value
            val min = if (m.groupValues[2] == "一") 15 else 45
            "${h}点${min}分"
        }
        // "八点半" -> "8点30分"
        s = Regex("""([$CN_NUM_CHARS\d]+)点半""").replace(s) { m ->
            val h = parseIntOrChinese(m.groupValues[1]) ?: return@replace m.value
            "${h}点30分"
        }
        // "十一点二十(分)" / "七点零五(分)" / "七点十分"
        s = Regex("""([$CN_NUM_CHARS\d]+)点([$CN_NUM_CHARS]+)分?""").replace(s) { m ->
            val h = parseIntOrChinese(m.groupValues[1]) ?: return@replace m.value
            val minRaw = m.groupValues[2]
            val min = parseChineseInt(minRaw) ?: return@replace m.value
            if (min in 0..59) "${h}点${min.toString().padStart(2, '0')}分" else m.value
        }
        // "八点(整)" -> "8点"
        s = Regex("""([$CN_NUM_CHARS]+)点整?""").replace(s) { m ->
            val h = parseChineseInt(m.groupValues[1]) ?: return@replace m.value
            if (h in 0..23) "${h}点" else m.value
        }

        // 6. Spoken sleep quality score: "质量四分" / "评分五分"
        s = Regex("""(质量|评分|打分)\s*([一二三四五])分?""").replace(s) { m ->
            val score = digitMap[m.groupValues[2][0]] ?: return@replace m.value
            "${m.groupValues[1]}${score}分"
        }

        return s
    }

    private fun parseIntOrChinese(token: String): Int? =
        token.toIntOrNull() ?: parseChineseInt(token)

    fun parseChineseInt(input: String): Int? {
        val text = input.trim()
        if (text.isEmpty()) return null
        text.toIntOrNull()?.let { return it }

        // Handle pure digit-by-digit spoken numbers like "零五" -> 5
        if (text.all { it in digitMap }) {
            var v = 0
            text.forEach { ch -> v = v * 10 + (digitMap[ch] ?: 0) }
            return v
        }

        var total = 0
        var section = 0
        var current = 0
        var sawAny = false

        for (ch in text) {
            when (ch) {
                in digitMap -> {
                    current = digitMap[ch]!!
                    sawAny = true
                }
                '十' -> {
                    val v = if (current == 0 && !sawAny) 1 else if (current == 0) 1 else current
                    section += v * 10
                    current = 0
                    sawAny = true
                }
                '百' -> {
                    section += (if (current == 0) 1 else current) * 100
                    current = 0
                    sawAny = true
                }
                '千' -> {
                    section += (if (current == 0) 1 else current) * 1000
                    current = 0
                    sawAny = true
                }
                '万' -> {
                    section = (section + current) * 10000
                    total += section
                    section = 0
                    current = 0
                    sawAny = true
                }
                else -> return null
            }
        }
        return if (sawAny) total + section + current else null
    }
}
