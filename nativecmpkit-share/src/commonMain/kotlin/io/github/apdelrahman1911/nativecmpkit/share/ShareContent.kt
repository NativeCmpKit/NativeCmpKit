package io.github.apdelrahman1911.nativecmpkit.share

import androidx.compose.runtime.Immutable
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile

/**
 * Represents content that can be shared using [ShareLauncher].
 *
 * Android adds the subject to the share intent. iOS supplies it through each
 * activity item's subject selector. The native macOS route sets the subject on
 * the selected sharing service. The web route supplies it as the Web Share API's
 * `title` for text, URLs and files. These routes preserve an empty string and
 * treat `null` as absent. The receiving app decides whether and how to use it.
 *
 * Desktop and web clipboard fallbacks copy the original text or URL without
 * subject metadata. A successful share does not guarantee subject delivery.
 * Web file sharing forwards the original browser `File` objects with their
 * names and MIME types. [File.mimeType] and [Files.mimeType] do not replace the
 * MIME types on those objects.
 */
@Immutable
sealed interface ShareContent {

    /**
     * Share plain text.
     *
     * @param text The text to share.
     * @param subject Optional metadata. See [ShareContent] for platform behavior.
     */
    data class Text(
        val text: String,
        val subject: String? = null,
    ) : ShareContent

    /**
     * Share a URL. On iOS, this may show a rich link preview.
     *
     * @param url The URL string to share.
     * @param subject Optional metadata. See [ShareContent] for platform behavior.
     */
    data class Url(
        val url: String,
        val subject: String? = null,
    ) : ShareContent

    /**
     * Share a single file.
     *
     * @param file The file to share.
     * @param mimeType The MIME type of the file (e.g., "image/png", "application/pdf").
     * @param subject Optional metadata. See [ShareContent] for platform behavior.
     */
    data class File(
        val file: KmpFile,
        val mimeType: String,
        val subject: String? = null,
    ) : ShareContent

    /**
     * Share multiple files.
     *
     * @param files The files to share.
     * @param mimeType The MIME type of the files (e.g., `image/\*`).
     * @param subject Optional metadata. See [ShareContent] for platform behavior.
     */
    data class Files(
        val files: List<KmpFile>,
        val mimeType: String,
        val subject: String? = null,
    ) : ShareContent
}
