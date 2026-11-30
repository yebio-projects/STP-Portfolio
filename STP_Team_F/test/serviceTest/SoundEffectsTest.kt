package serviceTest

import service.SoundEffects
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoundEffectsTest {
    @Test
    fun setEnabledUpdatesGlobalSoundState() {
        val previous = SoundEffects.isEnabled()

        try {
            SoundEffects.setEnabled(false)
            assertFalse(SoundEffects.isEnabled())

            SoundEffects.setEnabled(true)
            assertTrue(SoundEffects.isEnabled())
        } finally {
            SoundEffects.setEnabled(previous)
        }
    }
}
