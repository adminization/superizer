package cx.m42.superizer.host

import cx.m42.superizer.Superizer
import cx.m42.superizer.activation.Activation
import cx.m42.superizer.activation.ActivationResult
import cx.m42.superizer.app.AppId
import cx.m42.superizer.host.storage.RecentStore
import cx.m42.superizer.app.LockPolicy
import cx.m42.superizer.testing.FakeDeviceAuthenticator
import cx.m42.superizer.testing.FakeNetwork
import cx.m42.superizer.testing.FakeSecretVault
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

/** The "Recent" row on Home: the public apps opened last, newest first, and nothing else. */
class RecentAppsTest {

    @BeforeTest
    fun setUp() = isolatePrefs()

    private fun host(): Superizer = Superizer.build(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) {
        host(testHostInfo())
        network(FakeNetwork())
        deviceAuthenticator(FakeDeviceAuthenticator())
        secretVault(FakeSecretVault())
        register(StubApp("alpha"))
        register(StubApp("beta"))
        register(StubApp("gamma"))
        register(StubApp("guarded", lock = LockPolicy.Required))
        register(StubApp("hidden", hidden = true))
        register(StubApp("vault", secret = true))
        promoCodes(
            mapOf(
                "HIDDEN" to ActivationResult.Success(Activation(AppId("hidden"))),
                "VAULT" to ActivationResult.Success(Activation(AppId("vault"))),
            ),
        )
    }

    private suspend fun Superizer.openAndClose(id: String) {
        assertTrue(handler.launch(AppId(id)).isSuccess, "launch $id")
        handler.close(force = true)
    }

    @Test
    fun theLastOpenedComesFirstAndNoAppTwice() = runBlocking<Unit> {
        val superizer = host()
        superizer.openAndClose("alpha")
        superizer.openAndClose("beta")
        superizer.openAndClose("gamma")
        superizer.openAndClose("alpha")

        assertEquals(listOf("alpha", "gamma", "beta"), superizer.recent.value.map { it.value })
        // The next process reads the same row.
        assertEquals(superizer.recent.value, RecentStore().recent.value)
    }

    @Test
    fun hiddenSecretAndLockedAppsNeverGetIn() = runBlocking<Unit> {
        val superizer = host()
        superizer.openAndClose("guarded")
        for (code in listOf("HIDDEN", "VAULT")) {
            val result = assertIs<ActivationResult.Success>(superizer.activation.fromPromo(code))
            assertTrue(superizer.activation.apply(result.activation, source = "promo").isSuccess)
            superizer.handler.close(force = true)
        }
        superizer.openAndClose("hidden")
        superizer.openAndClose("alpha")

        assertEquals(listOf(AppId("alpha")), superizer.recent.value)
    }

    @Test
    fun theStoreKeepsOnlyItsLimit() {
        val store = RecentStore(limit = 3)
        listOf("app-a", "app-b", "app-c", "app-d").forEach { store.touch(AppId(it)) }
        assertEquals(listOf("app-d", "app-c", "app-b"), store.recent.value.map { it.value })
        store.forget(AppId("app-c"))
        assertEquals(listOf("app-d", "app-b"), store.recent.value.map { it.value })
    }
}
