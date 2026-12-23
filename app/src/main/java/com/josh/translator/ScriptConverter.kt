package com.josh.translator

import android.icu.text.Transliterator

/**
 * Converts Simplified Chinese output to Traditional characters so it is easy
 * for locals in Taiwan to read.
 *
 * Prototype strategy:
 * 1. Try the device ICU "Hans-Hant" transliterator (full coverage when the
 *    device ships that transform).
 * 2. Fall back to [BundledSimplifiedToTraditional], a deterministic mapping
 *    for common characters and a small set of everyday phrases.
 *
 * The bundled mapping is prototype-grade and does not claim perfect
 * conversion.
 */
interface ScriptConverter {
    fun toTraditional(text: String): String
}

class IcuWithBundledFallbackConverter(
    private val fallback: ScriptConverter = BundledSimplifiedToTraditional
) : ScriptConverter {

    private val icu: Transliterator? by lazy {
        // IDs vary by ICU version; try the known spellings, else fall back.
        listOf("Hans-Hant", "zh_Hans-zh_Hant", "Simplified-Traditional")
            .firstNotNullOfOrNull { id ->
                runCatching { Transliterator.getInstance(id) }.getOrNull()
            }
    }

    override fun toTraditional(text: String): String {
        if (text.isBlank()) return text
        val converted = icu?.let { runCatching { it.transliterate(text) }.getOrNull() }
        // Always run the bundled phrase layer afterwards: it fixes a few
        // everyday terms ICU leaves in Mainland wording, and is a no-op for
        // text that is already Traditional.
        return BundledSimplifiedToTraditional.applyPhraseOverrides(
            converted ?: fallback.toTraditional(text)
        )
    }
}

/**
 * Deterministic Simplified -> Traditional mapping for common characters.
 * Phrase overrides run first (protected from the character map) so ambiguous
 * characters (面, 发, 干, 后, 系, 只, 复, 准, 表, 松) resolve by context in
 * the phrases we know about.
 */
object BundledSimplifiedToTraditional : ScriptConverter {

    // Everyday phrase overrides, including a few very common local terms.
    // Deliberately small: the goal is understandable conversation, not heavy
    // Taiwan-specific localization.
    private val phraseOverrides: List<Pair<String, String>> = listOf(
        "出租车" to "計程車",
        "公交车" to "公車",
        "软件" to "軟體",
        "网络" to "網路",
        "视频" to "影片",
        "便利店" to "便利商店",
        "土豆" to "馬鈴薯", // 土豆 means peanut in Taiwan
        "菠萝" to "鳳梨",
        "胡萝卜" to "紅蘿蔔",
        "身份證" to "身分證",
        "身份证" to "身分證",
        "没关系" to "沒關係",
        "关系" to "關係",
        "联系" to "聯繫",
        "复习" to "複習",
        "恢复" to "恢復",
        "复杂" to "複雜",
        "准备" to "準備",
        "准时" to "準時",
        "头发" to "頭髮",
        "发现" to "發現",
        "发生" to "發生",
        "出发" to "出發",
        "发音" to "發音",
        "发票" to "發票",
        "干净" to "乾淨",
        "干杯" to "乾杯",
        "手表" to "手錶",
        "放松" to "放鬆",
        "松树" to "松樹",
        "见面" to "見面",
        "面子" to "面子",
        "皇后" to "皇后",
        "云南" to "雲南",
        "一只" to "一隻",
        "只有" to "只有",
        "里面" to "裡面",
        "这里" to "這裡",
        "那里" to "那裡",
        "哪里" to "哪裡",
        "后面" to "後面",
        "周末" to "週末",
        "上周" to "上週",
        "下周" to "下週",
        "为什么" to "為什麼",
        "什么" to "什麼",
        "怎么" to "怎麼",
        "怎么样" to "怎麼樣",
        "多少钱" to "多少錢",
        "洗手间" to "洗手間",
        "救护车" to "救護車",
        "饼干" to "餅乾",
        "公里" to "公里"
    ).sortedByDescending { it.first.length }

    // Pairs of (Simplified, Traditional) characters, concatenated.
    private const val CHAR_PAIRS: String =
        "这這个個们們为為国國语語说說话話请請谢謝对對时時间間现現点點钟鐘买買卖賣钱錢价價贵貴" +
        "饭飯面麵条條汤湯鸡雞猪豬鱼魚虾蝦热熱咸鹹车車运運机機场場铁鐵东東后後" +
        "爱愛乐樂听聽读讀写寫认認识識觉覺学學习習课課试試题題问問师師欢歡会會应该應該" +
        "还還样樣点點难難简簡单單饿餓开開关關门門厕廁医醫药藥体體头頭脚腳气氣风風云雲阴陰阳陽" +
        "万萬两兩张張盘盤双雙块塊号號钟鐘" +
        "动動运運篮籃骑騎边邊滩灘温溫" +
        "汉漢台臺译譯笔筆记記铅鉛钢鋼纸紙" +
        "迟遲误誤预預约約订訂换換补補证證护護驾駕" +
        "图圖书書馆館园園电電脑腦视視网網络絡" +
        "银銀邮郵厅廳馆館场場" +
        "红紅蓝藍绿綠黄黃颜顏" +
        "猫貓鸟鳥马馬鸭鴨" +
        "苹蘋柠檸檬檬" +
        "葱蔥姜薑酱醬浆漿萨薩饼餅盐鹽" +
        "内內带帶结結账帳单單统統编編" +
        "裤褲袜襪镜鏡钥鑰匙匙伞傘" +
        "谁誰几幾吗嗎么麼" +
        "给給让讓带帶转轉过過灯燈桥橋楼樓层層梯梯" +
        "饱飽觉覺" +
        "长長远遠旧舊" +
        "边邊旁旁" +
        "务務帮幫欢歡庆慶" +
        "险險紧緊" +
        "习習练練参參活活动動" +
        "签簽" +
        "语語词詞" +
        "费費" +
        "种種" +
        "类類" +
        "总總" +
        "结結" +
        "构構" +
        "选選" +
        "择擇" +
        "进進" +
        "达達" +
        "运運" +
        "远遠" +
        "违違" +
        "连連" +
        "迟遲" +
        "适適" +
        "选選" +
        "逊遜" +
        "递遞" +
        "逻邏" +
        "遗遺" +
        "邮郵" +
        "邻鄰" +
        "郑鄭" +
        "释釋" +
        "鉴鑑" +
        "针針" +
        "钓釣" +
        "钞鈔" +
        "钟鐘" +
        "钢鋼" +
        "钥鑰" +
        "钱錢" +
        "钻鑽" +
        "铁鐵" +
        "铃鈴" +
        "铅鉛" +
        "银銀" +
        "铜銅" +
        "铝鋁" +
        "锐銳" +
        "销銷" +
        "锁鎖" +
        "锅鍋" +
        "锋鋒" +
        "错錯" +
        "锡錫" +
        "锤錘" +
        "锦錦" +
        "键鍵" +
        "锻鍛" +
        "镜鏡" +
        "长長" +
        "门門" +
        "闪閃" +
        "闭閉" +
        "问問" +
        "闯闖" +
        "闲閒" +
        "间間" +
        "闹鬧" +
        "闻聞" +
        "阅閱" +
        "队隊" +
        "阳陽" +
        "阴陰" +
        "阶階" +
        "际際" +
        "陆陸" +
        "陈陳" +
        "随隨" +
        "隐隱" +
        "难難" +
        "雏雛" +
        "雾霧" +
        "静靜" +
        "非非" +
        "页頁" +
        "顶頂" +
        "项項" +
        "顺順" +
        "须須" +
        "顾顧" +
        "顿頓" +
        "预預" +
        "领領" +
        "颇頗" +
        "颈頸" +
        "频頻" +
        "题題" +
        "颜顏" +
        "额額" +
        "风風" +
        "飞飛" +
        "饭飯" +
        "饮飲" +
        "饰飾" +
        "饱飽" +
        "饲飼" +
        "饼餅" +
        "饿餓" +
        "馆館" +
        "馈饋" +
        "首首" +
        "香香" +
        "马馬" +
        "驱驅" +
        "验驗" +
        "骑騎" +
        "骗騙" +
        "骚騷" +
        "高高" +
        "鱼魚" +
        "鲜鮮" +
        "鸟鳥" +
        "鸡雞" +
        "鸭鴨" +
        "鹅鵝" +
        "黄黃" +
        "黑黑" +
        "默默" +
        "齐齊" +
        "齿齒" +
        "龄齡" +
        "龙龍"

    private val charMap: Map<Char, Char> = buildMap {
        var i = 0
        while (i + 1 < CHAR_PAIRS.length) {
            put(CHAR_PAIRS[i], CHAR_PAIRS[i + 1])
            i += 2
        }
    }

    override fun toTraditional(text: String): String {
        if (text.isBlank()) return text
        val (protectedText, restorations) = protectPhrases(text)
        val converted = buildString(protectedText.length) {
            for (ch in protectedText) append(charMap[ch] ?: ch)
        }
        return restorePhrases(converted, restorations)
    }

    /** Applies only the phrase overrides (used after ICU conversion). */
    fun applyPhraseOverrides(text: String): String {
        if (text.isBlank()) return text
        var result = text
        for ((from, to) in phraseOverrides) {
            if (from != to) result = result.replace(from, to)
        }
        return result
    }

    private fun protectPhrases(text: String): Pair<String, List<String>> {
        var result = text
        val restorations = mutableListOf<String>()
        for ((from, to) in phraseOverrides) {
            if (result.contains(from)) {
                val token = "\uE000${restorations.size}\uE001"
                restorations.add(to)
                result = result.replace(from, token)
            }
        }
        return result to restorations
    }

    private fun restorePhrases(text: String, restorations: List<String>): String {
        var result = text
        restorations.forEachIndexed { index, value ->
            result = result.replace("\uE000$index\uE001", value)
        }
        return result
    }
}
