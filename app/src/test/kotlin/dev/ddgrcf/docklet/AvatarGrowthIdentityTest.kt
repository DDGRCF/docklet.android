package dev.ddgrcf.docklet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.docklet.motion.PixelStack
import dev.ddgrcf.docklet.motion.growth.Activity
import dev.ddgrcf.docklet.motion.growth.Growth
import dev.ddgrcf.docklet.service.NotificationVisuals
import dev.ddgrcf.docklet.ui.AgentIdentities
import dev.ddgrcf.docklet.ui.AvatarSession
import dev.ddgrcf.docklet.ui.AgentIdentity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AvatarGrowthIdentityTest {
    @Test fun allSlotsSurvivePromotionAndNotificationReadsAndRejectOutOfRangeWrites() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val store = AgentIdentities(app, "catalog")
        assertEquals(54, PixelStack.characters.size)
        for (slot in PixelStack.characters.indices) {
            val session = AvatarSession("pi", "conv-$slot", "sid-$slot")
            val identity = AgentIdentity("pi", slot, PixelStack.character(slot).id)
            store.save(session.pending, identity)
            store.promote(session)
            assertNull(store.getOrNull(session.pending))
            assertEquals(slot, AgentIdentities(app, "catalog").getOrNull(session.key)?.portrait)
            for (invalid in listOf(-1, 54)) store.save(session.key, identity.copy(portrait = invalid))
            val read = AgentIdentities.lookup(app, "catalog", "conv-$slot", "sid-$slot", "pi")
            assertEquals(slot, read?.portrait)
            assertEquals(identity.name, read?.name)
        }
    }

    @Test fun growthSurvivesSessionKeyMigrationAndInvalidatesNotification() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val store = AgentIdentities(app, "garden")
        val seed = Growth(123)
        val identity = AgentIdentity("pi", 18, "Bot", growth = seed)
        val session = AvatarSession("pi", "conv", "sid")
        store.save(session.pending, identity)
        val before = NotificationVisuals.sessionAvatarBitmap(app, "garden", "", "sid", "pi")
        val grown = identity.copy(growth = seed.experience(Activity.BOND).preview(4))
        store.promote(session)
        store.save(session.key, grown)
        assertNull(store.getOrNull(session.pending))
        assertNull(AgentIdentities(app, "other").getOrNull(session.key))
        assertEquals(grown, AgentIdentities.lookup(app, "garden", "conv", "sid", "pi"))
        val after = NotificationVisuals.sessionAvatarBitmap(app, "garden", "conv", "sid", "pi")
        assertFalse(before.sameAs(after))
        assertSame(after, NotificationVisuals.sessionAvatarBitmap(app, "garden", "conv", "sid", "pi"))
        store.clear(session.key)
        store.save(session.key, identity.copy(growth = null))
        assertEquals(0, store.getOrNull(session.key)!!.motionGrowth!!.steps)
    }
}
