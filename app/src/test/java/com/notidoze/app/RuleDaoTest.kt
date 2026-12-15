package com.notidoze.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.AppDatabase
import com.notidoze.app.data.RuleEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 规则 DAO 回归：应用默认行为不进入规则列表排序，但必须在
 * 「应用默认行为」小节（appDefaultsFlow）里可见。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RuleDaoTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app defaults stay out of the list but are visible as defaults`() = runBlocking {
        val dao = db.ruleDao()
        dao.put(RuleEntity(enabled = true, packages = "com.a", action = ACTION_PASS, createdAt = 1))
        dao.put(
            RuleEntity(
                enabled = true,
                packages = "com.b",
                appDefault = true,
                action = ACTION_NAP,
                createdAt = 0,
            )
        )

        assertEquals(listOf("com.a"), dao.all().map { it.packages })
        assertEquals(listOf("com.b"), dao.appDefaultsFlow().first().map { it.packages })
        assertEquals("com.b", dao.appDefaultFor("com.b")?.packages)
    }

    @Test
    fun `byId returns the row used by matched rule detail`() = runBlocking {
        val dao = db.ruleDao()
        val id = dao.put(RuleEntity(enabled = true, packages = "com.a", action = ACTION_PASS))
        val row = dao.byId(id)
        assertNotNull(row)
        assertEquals("com.a", row!!.packages)
    }
}
