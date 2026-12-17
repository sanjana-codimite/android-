package com.crispstatus.app.diag

/** Shortens media URIs and storage paths to their last segment before text goes into a report. */
object Redact {
    private val uriPattern = Regex("""(content|file)://\S+""")
    private val storagePathPattern = Regex("""/(storage|sdcard|mnt)/\S+""")

    fun paths(text: String): String = text
        .replace(uriPattern) { "<uri>/" + it.value.trimEnd('/').substringAfterLast('/') }
        .replace(storagePathPattern) { ".../" + it.value.trimEnd('/').substringAfterLast('/') }
}
