package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.plugin.api.CapabilityKey
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginAppLifecycle
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDependency
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginFactory
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.runtime.PluginDiagnosticCode
import com.upcpocket.app.plugin.runtime.PluginRuntime
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginPage
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.plugin.ui.PluginUiContributor
import com.upcpocket.app.plugin.ui.PluginUiRegistry
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class HostPluginFaultIsolationTest {

    private val alphaCap = CapabilityKey("alpha.cap", String::class.java)
    private val betaCap = CapabilityKey("beta.cap", String::class.java)

    private class TestPlugin(
        override val descriptor: PluginDescriptor,
        private val cap: Pair<CapabilityKey<String>, String>? = null,
        private val routeRaw: String? = null,
        private val onCreateThrow: Boolean = false,
        private val onStartThrow: Boolean = false,
        private val onDeactivate: () -> Unit = {},
    ) : Plugin, PluginUiContributor, PluginAppLifecycle {
        override val pluginId: PluginId get() = descriptor.id

        override fun capabilities(): List<PluginCapability> =
            cap?.let { listOf(PluginCapability(it.first, it.second)) } ?: emptyList()

        override fun contribute(registry: PluginUiRegistry) {
            val r = routeRaw ?: return
            val route = PluginRouteId.parse(r)
            registry.addPage(PluginPage(route, pluginId) { })
            registry.addEntry(
                PluginEntry(
                    entryId = UiEntryId.parse(r),
                    pluginId = pluginId,
                    surface = UiSurface.HOME_SERVICES,
                    order = 10,
                    title = r,
                    subtitle = r,
                    icon = UiIcon.APPS,
                    route = route,
                    category = UiCategory.CAMPUS,
                ),
            )
        }

        override fun onAppCreated() {
            if (onCreateThrow) error("synthetic onAppCreated boom")
        }

        override suspend fun onAppStart() {
            if (onStartThrow) error("synthetic onAppStart boom")
        }

        override fun onAppDeactivated() = onDeactivate()
    }

    @Test
    fun `host plugin runtime plan succeeds without constructing plugin instances`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        AppGraph.init(context)
        val runtime = AppGraph.createHostPluginRuntime()
        val plan = runtime.plan()
        assertTrue("Expected clean host plugin plan, got ${plan.diagnostics}", plan.isValid)
        assertEquals(17, plan.ordered.size)
    }

    @Test
    fun `construction failure is isolated in release and removes dependent entry and capability`() {
        var registeredWithoutConstruct = true
        val coordinator = HostPluginCoordinator(
            runtimeProvider = {
                PluginRuntime().apply {
                    register(
                        PluginDescriptor(PluginId.parse("alpha"), "1.0.0", capabilities = setOf(alphaCap.id)),
                        PluginFactory { error("secret constructor boom") },
                    )
                    register(
                        PluginDescriptor(
                            PluginId.parse("beta"),
                            "1.0.0",
                            dependencies = listOf(PluginDependency(PluginId.parse("alpha"), required = true)),
                            capabilities = setOf(betaCap.id),
                        ),
                        PluginFactory {
                            TestPlugin(
                                PluginDescriptor(PluginId.parse("beta"), "1.0.0", capabilities = setOf(betaCap.id)),
                                betaCap to "ok",
                                "beta.home",
                            )
                        },
                    )
                    register(
                        PluginDescriptor(PluginId.parse("gamma"), "1.0.0"),
                        PluginFactory { TestPlugin(PluginDescriptor(PluginId.parse("gamma"), "1.0.0"), routeRaw = "gamma.home") },
                    )
                }.also {
                    registeredWithoutConstruct = true
                }
            },
            isDebug = false,
            warnLog = {},
        )
        assertTrue(registeredWithoutConstruct)

        coordinator.start()

        assertFalse(coordinator.isPluginActive(PluginId.parse("alpha")))
        assertFalse(coordinator.isPluginActive(PluginId.parse("beta")))
        assertTrue(coordinator.isPluginActive(PluginId.parse("gamma")))
        assertNull(coordinator.activePlugins.capability(alphaCap))
        assertNull(coordinator.activePlugins.capability(betaCap))
        assertTrue(coordinator.uiState.value.pages.none { it.routeId.value == "beta.home" })
        assertTrue(coordinator.uiState.value.pages.any { it.routeId.value == "gamma.home" })
        assertTrue(coordinator.uiState.value.entriesFor(UiSurface.HOME_SERVICES).none { it.route?.value == "beta.home" })
        assertEquals(
            setOf(PluginDiagnosticCode.CREATION_FAILED, PluginDiagnosticCode.DEPENDENCY_DISABLED),
            coordinator.pluginDiagnostics.map { it.code }.toSet(),
        )
    }

    @Test
    fun `onAppCreated and onAppStart lifecycle failures isolate broken plugins and prune ui snapshot`() = runTest {
        val deactivated = mutableListOf<String>()
        val alphaDesc = PluginDescriptor(PluginId.parse("alpha"), "1.0.0", capabilities = setOf(alphaCap.id))
        val betaDesc = PluginDescriptor(PluginId.parse("beta"), "1.0.0", capabilities = setOf(betaCap.id))
        val gammaDesc = PluginDescriptor(PluginId.parse("gamma"), "1.0.0")

        val coordinator = HostPluginCoordinator(
            runtimeProvider = {
                PluginRuntime()
                    .register(alphaDesc) {
                        TestPlugin(alphaDesc, alphaCap to "a", "alpha.home", onCreateThrow = true) {
                            deactivated += "alpha"
                            throw AssertionError("synthetic teardown failure")
                        }
                    }
                    .register(betaDesc) {
                        TestPlugin(betaDesc, betaCap to "b", "beta.home", onStartThrow = true) { deactivated += "beta" }
                    }
                    .register(gammaDesc) { TestPlugin(gammaDesc, routeRaw = "gamma.home") }
            },
            isDebug = false,
            warnLog = {},
        )

        coordinator.start()
        assertEquals(3, coordinator.activePlugins.ordered.size)

        coordinator.notifyCreated()
        assertFalse(coordinator.isPluginActive(PluginId.parse("alpha")))
        assertNull(coordinator.activePlugins.capability(alphaCap))
        assertTrue(coordinator.uiState.value.pages.none { it.routeId.value == "alpha.home" })
        assertTrue(coordinator.uiState.value.entriesFor(UiSurface.HOME_SERVICES).none { it.route?.value == "alpha.home" })
        assertTrue(coordinator.isPluginActive(PluginId.parse("beta")))
        assertEquals(listOf("alpha"), deactivated)

        coordinator.restore()
        assertFalse(coordinator.isPluginActive(PluginId.parse("beta")))
        assertNull(coordinator.activePlugins.capability(betaCap))
        assertTrue(coordinator.uiState.value.pages.none { it.routeId.value == "beta.home" })
        assertTrue(coordinator.isPluginActive(PluginId.parse("gamma")))
        assertTrue(coordinator.uiState.value.pages.any { it.routeId.value == "gamma.home" })
        assertEquals(3, coordinator.pluginDiagnostics.size)
        assertTrue(coordinator.pluginDiagnostics.all { it.code == PluginDiagnosticCode.LIFECYCLE_FAILED })
        assertTrue(coordinator.pluginDiagnostics.none { "synthetic" in it.detail })
        coordinator.restore()
        assertEquals(listOf("alpha", "beta"), deactivated)
    }

    @Test
    fun `debug build fails fast when lifecycle recovery throws`() = runTest {
        val alphaDesc = PluginDescriptor(PluginId.parse("alpha"), "1.0.0")
        val coordinator = HostPluginCoordinator(
            runtimeProvider = {
                PluginRuntime().register(alphaDesc) { TestPlugin(alphaDesc, onStartThrow = true) }
            },
            isDebug = true,
            warnLog = {},
        )
        coordinator.start()
        var thrown: IllegalStateException? = null
        try {
            coordinator.restore()
        } catch (e: IllegalStateException) {
            thrown = e
        }
        assertTrue("Expected IllegalStateException when debug lifecycle fails", thrown != null)
    }
}
