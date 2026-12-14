package com.notidoze.app

import com.notidoze.app.util.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {

    @Test
    fun `plain fields are joined without quoting`() {
        assertEquals(
            "a,b,c\r\n",
            CsvExporter.toCsv(listOf(listOf("a", "b", "c"))).removePrefix("\uFEFF"),
        )
    }

    @Test
    fun `comma and quote are escaped`() {
        assertEquals("\"a,b\"", CsvExporter.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", CsvExporter.escape("say \"hi\""))
    }

    @Test
    fun `newline is quoted`() {
        assertEquals("\"a\nb\"", CsvExporter.escape("a\nb"))
    }

    @Test
    fun `csv starts with utf8 bom for excel`() {
        assertTrue(CsvExporter.toCsv(emptyList()).startsWith("\uFEFF"))
    }

    @Test
    fun `row keeps nine columns matching csv header`() {
        val row = CsvExporter.row(
            status = "已放行",
            appName = "应用",
            packageName = "com.example",
            title = "标题",
            text = "内容,含逗号",
            postedAt = "2026-12-14 10:00:00",
            releaseAt = "",
            releasedAt = "",
            silent = true,
        )
        assertEquals(9, row.size)
        assertEquals("1", row[8])
        assertEquals("\"内容,含逗号\"", CsvExporter.escape(row[4]))
    }
}
