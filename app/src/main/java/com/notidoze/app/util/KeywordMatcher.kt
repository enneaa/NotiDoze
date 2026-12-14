package com.notidoze.app.util

/**
 * 关键字匹配纯逻辑（可单测）：
 * - 支持逗号/分号/换行分隔的关键字列表
 * - 支持正则模式（非法表达式自动降级为普通关键字）
 * - 支持匹配范围：标题+正文 / 仅标题 / 仅正文
 */
object KeywordMatcher {

    const val SCOPE_ALL = 0
    const val SCOPE_TITLE_ONLY = 1
    const val SCOPE_TEXT_ONLY = 2

    /** 普通模式分隔符：逗号/分号/换行 */
    private val PLAIN_SEPS = charArrayOf(',', '，', ';', '；', '\n')

    /** 正则模式分隔符：仅换行（逗号是正则量词 {m,n} 的一部分，不能拆） */
    private val REGEX_SEPS = charArrayOf('\n')

    /** 解析分隔的关键字串为非空列表；正则模式下只用换行分隔 */
    fun parse(raw: String, regexEnabled: Boolean = false): List<String> =
        raw.split(*(if (regexEnabled) REGEX_SEPS else PLAIN_SEPS))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * 命中判定。[title]/[text]/[bigText] 空内容传 "" 即可。
     * 关键字为空或全部匹配域为空时返回 false。
     */
    fun hit(
        keywords: String,
        regexEnabled: Boolean,
        scope: Int,
        title: String,
        text: String,
        bigText: String?,
    ): Boolean {
        val kw = parse(keywords, regexEnabled)
        if (kw.isEmpty()) return false
        val hay = when (scope) {
            SCOPE_TITLE_ONLY -> title
            SCOPE_TEXT_ONLY -> listOfNotNull(
                text.ifBlank { null },
                bigText?.takeIf { it.isNotBlank() },
            ).joinToString("\n")
            else -> "$title\n$text\n${bigText ?: ""}"
        }
        if (hay.isBlank()) return false
        return kw.any {
            if (regexEnabled) {
                try {
                    Regex(it, RegexOption.IGNORE_CASE).containsMatchIn(hay)
                } catch (_: Exception) {
                    // 非法正则降级为普通关键字匹配
                    hay.contains(it, ignoreCase = true)
                }
            } else {
                hay.contains(it, ignoreCase = true)
            }
        }
    }
}
