package com.garulf.musicassistanttv

import android.content.Context
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionStoreTest {
    private val prefs = RuntimeEnvironment.getApplication()
        .getSharedPreferences("test", Context.MODE_PRIVATE)
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private var deleted = false
    private val store = ConnectionStore(prefs, { key }, { deleted = true })
    private val connection = Connection("https://music.example.org", "example credential", "kitchen")

    @Test
    fun savesEncryptedTokenAndIndependentPlayerChoice() {
        assertNull(store.load())
        store.save(connection)
        assertFalse(prefs.all.values.contains(connection.token))
        assertFalse(connection.toString().contains(connection.token))
        val firstCiphertext = prefs.getString("token", null)
        store.save(connection)
        assertNotEquals(firstCiphertext, prefs.getString("token", null))
        assertEquals("kitchen", store.load()!!.playerId)
        store.select("living-room")
        val restored = ConnectionStore(prefs, { key }, {}).load()!!
        assertEquals(connection.url, restored.url)
        assertEquals(connection.token, restored.token)
        assertEquals("living-room", restored.playerId)
        store.clear()
        assertTrue(deleted)
        assertNull(store.load())
    }

    @Test
    fun changedServerCannotReceiveStoredToken() {
        store.save(connection)
        prefs.edit().putString("url", "https://other.example.org").commit()
        val error = assertThrows(MusicError::class.java) { store.load() }
        assertFalse(error.message.orEmpty().contains(connection.token))
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun unreadableKeyCanBeForgotten() {
        store.save(connection)
        val unavailable = ConnectionStore(prefs, { error("key unavailable") }, {})
        assertThrows(MusicError::class.java) { unavailable.load() }
        unavailable.clear()
        assertNull(unavailable.load())
    }
}
