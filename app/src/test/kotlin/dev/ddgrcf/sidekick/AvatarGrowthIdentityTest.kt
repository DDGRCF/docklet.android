package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.service.NotificationVisuals
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AvatarSession
import dev.ddgrcf.sidekick.ui.AgentIdentity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AvatarGrowthIdentityTest {
    @Test fun firstNotificationRepairsOnlyRetiredPortraitsAcrossStores() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefs = app.getSharedPreferences(AgentIdentities.PREFS_NAME, Context.MODE_PRIVATE)
        val session = AvatarSession("pi", "conv", "sid")
        fun key(bridge: String, id: String) = "${bridge.length}:$bridge:conv:${id.length}:$id"
        val target = key("a:b", session.key)
        val pending = key("other", session.pending)
        val member = key("other", AvatarSession.member("team", "pi"))
        val growth = Growth(123).experience(Activity.STUDY, task = true)
        val setup = prefs.edit().clear()
            .putInt("$target/avatar", 36).putString("$target/name", "伙伴").putString("$target/bio", "简介")
            .putString("$target/growth", growth.encode()).putLong("$target/born", 20100L)
            .putInt("$pending/avatar", 36).putString("$pending/instance", "123")
            .putInt("$member/avatar", 36).putInt("5:other:conv:2:invalid/avatar", 36)
            .putInt("${key("other", "unknown")}/avatar", 54)
        for (slot in 0..35) setup.putInt("${key("other", "user$slot")}/avatar", slot)
        setup.apply()

        val notification = checkNotNull(AgentIdentities.lookup(app, "a:b", "conv", "sid", "pi"))
        assertEquals("cube_bot", PixelStack.character(notification.portrait).id)
        assertEquals("伙伴", notification.name)
        assertEquals("简介", notification.bio)
        for (id in listOf(target, pending, member)) assertEquals(18, prefs.getInt("$id/avatar", -1))
        assertEquals(growth.encode(), prefs.getString("$target/growth", null))
        assertEquals(20100L, prefs.getLong("$target/born", 0L))
        assertEquals("123", prefs.getString("$pending/instance", null))
        assertEquals(36, prefs.getInt("5:other:conv:2:invalid/avatar", -1))
        val other = AgentIdentities(app, "other")
        assertNull(other.getOrNull("unknown"))
        for (slot in 0..35) assertEquals(slot, other.getOrNull("user$slot")?.portrait)
        val store = AgentIdentities(app, "a:b")
        assertEquals(notification, store.getOrNull(session.key, "pi"))
        store.save(session.key, notification.copy(portrait = 36))
        assertEquals(36, AgentIdentities.lookup(app, "a:b", "conv", "sid", "pi")?.portrait)
        assertEquals(36, AgentIdentities(app, "a:b").getOrNull(session.key)?.portrait)
    }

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
