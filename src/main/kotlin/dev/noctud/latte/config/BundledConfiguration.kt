package dev.noctud.latte.config

/**
 * The definitions the plugin ships for Latte and Nette, as `latte-intellij.xml` files of its own.
 * Nette's switch on when its package is installed.
 */
object BundledConfiguration {

    enum class Source(
        val resource: String,
        /** Also what turns the definitions off in the settings: Nette's are all turned off with Nette. */
        val vendor: LatteConfiguration.Vendor,
        /** The composer package the definitions belong to, or null when they are always on. */
        val composerPackage: String?,
    ) {
        LATTE("/config/latte.xml", LatteConfiguration.Vendor.LATTE, null),
        NETTE_APPLICATION("/config/nette-application.xml", LatteConfiguration.Vendor.NETTE_APPLICATION, "nette/application"),
        NETTE_FORMS("/config/nette-forms.xml", LatteConfiguration.Vendor.NETTE_FORMS, "nette/forms"),
        NETTE_CACHING("/config/nette-caching.xml", LatteConfiguration.Vendor.NETTE_APPLICATION, "nette/caching"),
        NETTE_ASSETS("/config/nette-assets.xml", LatteConfiguration.Vendor.NETTE_APPLICATION, "nette/assets"),
    }

    private val data: Map<Source, LatteXmlData> by lazy {
        // values(), not entries: PhpStorm 2023.2 runs plugins on a Kotlin library older than entries.
        Source.values().associateWith { source ->
            val text = BundledConfiguration::class.java.getResourceAsStream(source.resource)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: error("Missing bundled ${source.resource}")
            LatteXmlReader.read(text, source.vendor, source.vendor.getName()) ?: error("Unreadable bundled ${source.resource}")
        }
    }

    @JvmStatic
    fun get(source: Source): LatteXmlData {
        return data.getValue(source)
    }
}
