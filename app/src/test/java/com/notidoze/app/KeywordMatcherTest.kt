package com.notidoze.app

import com.notidoze.app.util.KeywordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeywordMatcherTest {

    @Test
    fun `parse splits on comma semicolon newline`() {
        assertEquals(
            listOf("验证码", "开会"),
            KeywordMatcher.parse("验证码，开会; \n"),
        )
        assertTrue(KeywordMatcher.parse("  ,,；").isEmpty())
    }

    @Test
    fun `empty keywords never hit`() {
        assertFalse(KeywordMatcher.hit("", false, KeywordMatcher.SCOPE_ALL, "标题", "正文", null))
        assertFalse(KeywordMatcher.hit(" ,, ", false, KeywordMatcher.SCOPE_ALL, "标题", "正文", null))
    }

    @Test
    fun `plain keyword matches title or text case insensitive`() {
        assertTrue(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_ALL, "您的验证码", "", null))
        assertTrue(KeywordMatcher.hit("meeting", false, KeywordMatcher.SCOPE_ALL, "提醒", "Team MEETING at 3pm", null))
        assertFalse(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_ALL, "早安", "吃了吗", null))
    }

    @Test
    fun `scope title only ignores text`() {
        assertTrue(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_TITLE_ONLY, "验证码 8848", "", null))
        assertFalse(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_TITLE_ONLY, "登录提醒", "您的验证码是 8848", null))
    }

    @Test
    fun `scope text only ignores title and uses big text`() {
        assertTrue(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_TEXT_ONLY, "验证码在标题", "正文无关", "大文本里有验证码"))
        assertFalse(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_TEXT_ONLY, "标题验证码", "正文无关", null))
        assertFalse(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_TEXT_ONLY, "标题验证码", "", null))
    }

    @Test
    fun `scope all uses title text and big text`() {
        assertTrue(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_ALL, "", "", "验证码 8848"))
    }

    @Test
    fun `regex mode matches pattern`() {
        assertTrue(KeywordMatcher.hit("\\d{4,6}", true, KeywordMatcher.SCOPE_ALL, "验证码 8848", "", null))
        assertFalse(KeywordMatcher.hit("\\d{9,}", true, KeywordMatcher.SCOPE_ALL, "验证码 8848", "", null))
    }

    @Test
    fun `regex mode keeps braces and splits only on newline`() {
        assertEquals(
            listOf("\\d{4,6}", "\\w+"),
            KeywordMatcher.parse("\\d{4,6}\n\\w+", true),
        )
        assertEquals(
            listOf("\\d{4,6}"),
            KeywordMatcher.parse("\\d{4,6}", true),
        )
    }

    @Test
    fun `invalid regex falls back to plain keyword`() {
        assertTrue(KeywordMatcher.hit("验证码(", true, KeywordMatcher.SCOPE_ALL, "输入验证码(必填)", "", null))
        assertFalse(KeywordMatcher.hit("验证码(", true, KeywordMatcher.SCOPE_ALL, "您的验证码", "", null))
    }

    @Test
    fun `blank haystack never hits`() {
        assertFalse(KeywordMatcher.hit("验证码", false, KeywordMatcher.SCOPE_TEXT_ONLY, "标题含验证码", "", null))
    }
}
