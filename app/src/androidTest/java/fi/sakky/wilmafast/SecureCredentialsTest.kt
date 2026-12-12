package fi.sakky.wilmafast

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val TEST_PREFS = "secure_credentials_test"

@RunWith(AndroidJUnit4::class)
class SecureCredentialsTest {

    private lateinit var context: Context
    private lateinit var prefs: android.content.SharedPreferences

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        prefs = context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        prefs.edit().clear().commit()
    }

    @Test
    fun credentialsRoundTripAndNeverLandInPlaintext() {
        assertTrue(SecureCredentials.save(prefs, "student@example.fi", "hunter2"))

        val loaded = SecureCredentials.load(prefs)
        assertEquals("student@example.fi", loaded.username)
        assertEquals("hunter2", loaded.password)

        assertFalse(prefs.contains("username"))
        assertFalse(prefs.contains("password"))
        val stored = prefs.all.values.joinToString(" ")
        assertFalse("plaintext username leaked", stored.contains("student@example.fi"))
        assertFalse("plaintext password leaked", stored.contains("hunter2"))
    }

    @Test
    fun legacyPlaintextPrefsAreMigratedAndRemoved() {
        prefs.edit()
            .putString("username", "legacy@example.fi")
            .putString("password", "legacy-secret")
            .commit()

        val loaded = SecureCredentials.load(prefs)
        assertEquals("legacy@example.fi", loaded.username)
        assertEquals("legacy-secret", loaded.password)

        assertNull(prefs.getString("username", null))
        assertNull(prefs.getString("password", null))
        assertTrue(prefs.contains("enc_username"))
        assertTrue(prefs.contains("enc_password"))
    }

    @Test
    fun corruptCiphertextIsReportedAsMissingInsteadOfCrashing() {
        prefs.edit()
            .putString("enc_username", "not-base64!!")
            .putString("enc_password", "also-broken")
            .commit()

        val loaded = SecureCredentials.load(prefs)
        assertEquals("", loaded.username)
        assertEquals("", loaded.password)
    }
}
