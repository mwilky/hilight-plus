package com.mwilky.hilight.plus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings file: every type comes back as it went in, and the licence never travels. */
class SettingsBackupTest {

    private val settings: Map<String, Any> = mapOf(
        "onboarding_completed" to true,
        "quiet_hours_start_min" to 1320,
        "other_contacts_color" to 0xFFFF0000L,
        "other_contacts_brightness" to 0.75f,
        "app_rules_json" to """[{"packageName":"com.whatsapp"}]""",
        "pause_last_duration" to "ONE_HOUR",
        "some_set" to setOf("a", "b")
    )

    @Test
    fun everyTypeRoundTrips() {
        val restored = SettingsBackup.decode(SettingsBackup.encode(settings, appVersionCode = 18)).getOrThrow()
        assertEquals(settings, restored)
    }

    @Test
    fun licenceAndAPauseInForceAreLeftOut() {
        val withLicence = settings + mapOf(
            "purchased" to true,
            "trial_start_ms" to 123L,
            "pause_until_ms" to 456L,
            "pause_features" to "notifications"
        )
        val restored = SettingsBackup.decode(SettingsBackup.encode(withLicence, appVersionCode = 18)).getOrThrow()
        assertEquals(settings, restored)
    }

    @Test
    fun aHandEditedFileCannotUnlockTheApp() {
        val raw = """{"format":"${SettingsBackup.FORMAT}","version":1,"settings":{"purchased":{"type":"boolean","value":true}}}"""
        assertFalse("purchased" in SettingsBackup.decode(raw).getOrThrow())
    }

    @Test
    fun anythingElseIsRejectedWhole() {
        assertTrue(SettingsBackup.decode("not json").isFailure)
        assertTrue(SettingsBackup.decode("""{"format":"something-else","version":1,"settings":{}}""").isFailure)
        assertTrue(SettingsBackup.decode("""{"format":"${SettingsBackup.FORMAT}","version":99,"settings":{}}""").isFailure)
        val badType = """{"format":"${SettingsBackup.FORMAT}","version":1,"settings":{"x":{"type":"bytes","value":"AA=="}}}"""
        assertTrue(SettingsBackup.decode(badType).isFailure)
    }

    @Test
    fun schemaValidationRejectsTypeMismatchForKnownKeys() {
        assertTrue(AppStore.isCompatibleBackupValue("quiet_hours_start_min", 1320))
        assertFalse(AppStore.isCompatibleBackupValue("quiet_hours_start_min", "22:00"))
        assertTrue(AppStore.isCompatibleBackupValue("other_contacts_brightness", 0.5f))
        assertFalse(AppStore.isCompatibleBackupValue("other_contacts_brightness", 50))
        assertTrue(AppStore.isCompatibleBackupValue("automation_intents_enabled", true))
        assertFalse(AppStore.isCompatibleBackupValue("automation_intents_enabled", "true"))
        assertTrue(AppStore.isCompatibleBackupValue("future_unknown_key", "anything"))
    }

    @Test
    fun upsertRuleDeduplicatesWhenRenamingOntoAnExistingName() {
        val alice = ContactRule(id = "1", name = "Alice")
        val bob = ContactRule(id = "2", name = "Bob")
        val renamed = bob.copy(name = "alice")

        val updated = AppStore.upsertRule(listOf(alice, bob), renamed) {
            it.id == renamed.id || it.name.equals(renamed.name, ignoreCase = true)
        }
        assertEquals(listOf(renamed), updated)
    }
}
