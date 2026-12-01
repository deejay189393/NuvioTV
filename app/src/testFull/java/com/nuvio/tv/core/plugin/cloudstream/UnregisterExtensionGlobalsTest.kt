package com.nuvio.tv.core.plugin.cloudstream

import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnregisterExtensionGlobalsTest {

    private val added = mutableListOf<Any>()

    // Stands in for the library's extractorApis, whose built-in extractors need Rhino, which
    // unit tests do not have.
    private val extractorApis = mutableListOf<ExtractorApi>()

    @After
    fun removeLeftovers() {
        APIHolder.apis.filter { candidate -> added.any { it === candidate } }
            .forEach { APIHolder.removePluginMapping(it) }
        synchronized(APIHolder.allProviders) {
            APIHolder.allProviders.removeAll { candidate -> added.any { it === candidate } }
        }
    }

    @Test
    fun `removes the extension's instances and the ones its plugin registered, nothing else`() {
        val extensionLoader = ExtensionClassLoader(javaClass.classLoader!!)
        val extensionExtractor = extensionLoader.newInstance(ExtensionExtractor::class.java.name) as ExtractorApi
        val extensionProvider = extensionLoader.newInstance(ExtensionProvider::class.java.name) as MainAPI
        val pluginRegisteredExtractor = SharedClassExtractor("https://plugin-registered.invalid")
        val otherExtractor = SharedClassExtractor("https://other-extension.invalid")
        val otherProvider = SharedClassProvider()
        val extractorsBefore = extractorApis.toList()
        val providersBefore = APIHolder.apis.toList()

        register(extensionExtractor, pluginRegisteredExtractor, otherExtractor)
        register(extensionProvider, otherProvider)

        unregisterExtensionGlobals(extensionLoader, listOf(pluginRegisteredExtractor), extractorApis)

        assertEquals(extractorsBefore + otherExtractor, extractorApis.toList())
        assertEquals(providersBefore + otherProvider, APIHolder.apis.toList())
        assertFalse(APIHolder.allProviders.any { it === extensionProvider })
        assertTrue(APIHolder.allProviders.any { it === otherProvider })
    }

    @Test
    fun `removes every copy when an instance was registered twice`() {
        val extensionLoader = ExtensionClassLoader(javaClass.classLoader!!)
        val extensionExtractor = extensionLoader.newInstance(ExtensionExtractor::class.java.name) as ExtractorApi
        val extractorsBefore = extractorApis.toList()

        register(extensionExtractor, extensionExtractor)

        unregisterExtensionGlobals(extensionLoader, emptyList(), extractorApis)

        assertEquals(extractorsBefore, extractorApis.toList())
    }

    private fun register(vararg extractors: ExtractorApi) {
        added.addAll(extractors)
        synchronized(extractorApis) { extractorApis.addAll(extractors) }
    }

    private fun register(vararg providers: MainAPI) {
        added.addAll(providers)
        providers.forEach { provider ->
            synchronized(APIHolder.allProviders) { APIHolder.allProviders.add(provider) }
            APIHolder.addPluginMapping(provider)
        }
    }

    /** Defines its own copy of the extension test classes, like the DexClassLoader of a .cs3 file. */
    private class ExtensionClassLoader(parent: ClassLoader) : ClassLoader(parent) {
        private val ownClasses = setOf(ExtensionExtractor::class.java.name, ExtensionProvider::class.java.name)

        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name !in ownClasses) return super.loadClass(name, resolve)
            synchronized(this) {
                findLoadedClass(name)?.let { return it }
                val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
                return defineClass(name, bytes, 0, bytes.size)
            }
        }

        fun newInstance(name: String): Any = loadClass(name).getDeclaredConstructor().newInstance()
    }
}

class ExtensionExtractor : ExtractorApi() {
    override val name = "ExtensionExtractor"
    override val mainUrl = "https://extension.invalid"
    override val requiresReferer = false
}

class ExtensionProvider : MainAPI() {
    override var name = "ExtensionProvider"
    override var mainUrl = "https://extension.invalid"
}

private class SharedClassExtractor(override val mainUrl: String) : ExtractorApi() {
    override val name = "SharedClassExtractor"
    override val requiresReferer = false
}

private class SharedClassProvider : MainAPI() {
    override var name = "SharedClassProvider"
    override var mainUrl = "https://other-extension.invalid"
}
