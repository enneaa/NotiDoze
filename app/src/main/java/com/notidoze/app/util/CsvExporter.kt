package com.notidoze.app.util

/**
 * 历史记录 CSV 导出（纯函数，便于 JVM 单测）。
 * 列顺序与 `strings.csv_header` 一致：
 * 状态 / 应用 / 包名 / 标题 / 内容 / 送达时间 / 计划叫醒 / 实际叫醒 / 静音。
 */
object CsvExporter {

    /** 按 RFC 4180 转义：含逗号、引号、换行时加引号，内部引号翻倍 */
    fun escape(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuote) "\"$escaped\"" else escaped
    }

    /** 生成 CSV 文本；带 UTF-8 BOM，便于 Excel 正确识别中文 */
    fun toCsv(rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        rows.forEach { row ->
            sb.append(row.joinToString(",") { escape(it) })
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun row(
        status: String,
        appName: String,
        packageName: String,
        title: String,
        text: String,
        postedAt: String,
        releaseAt: String,
        releasedAt: String,
        silent: Boolean,
    ): List<String> = listOf(
        status,
        appName,
        packageName,
        title,
        text,
        postedAt,
        releaseAt,
        releasedAt,
        if (silent) "1" else "0",
    )
}
