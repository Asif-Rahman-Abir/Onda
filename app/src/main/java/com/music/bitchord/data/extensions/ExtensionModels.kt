package com.music.bitchord.data.extensions

/**
 * Capabilities declared by an installable extension.
 */
data class ExtensionCapabilities(
    val source: Boolean = false,
    val lyrics: Boolean = false,
    val lossless: Boolean = false,
    val hiRes: Boolean = false,
    val atmos: Boolean = false,
)

/**
 * Metadata manifest for an extension in the Mornye Extensions store.
 */
data class ExtensionManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val author: String = "",
    val verificationUrl: String? = null,
    val capabilities: ExtensionCapabilities = ExtensionCapabilities(),
)

/**
 * An installed extension with its enabled state and optional last refusal note.
 */
data class InstalledExtension(
    val manifest: ExtensionManifest,
    val enabled: Boolean = true,
    val lastRefusalReason: String? = null,
)
