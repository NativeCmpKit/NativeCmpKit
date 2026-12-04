// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.picker.platform

import java.awt.Window

/**
 * JNI bridge to the native file picker library built with Rust + rfd.
 * The dialog creation methods accept zero for the reserved parent argument.
 * Owned requests use separate native lease IDs and never enter the standalone show methods.
 */
internal object NativeFilePickerBridge {

    init {
        loadNativeLibrary()
        check(abiVersion() == 1) { "Incompatible native file-picker ABI (expected 1)" }
    }

    /** Non-GUI version handshake; payload provenance is verified separately by packaging. */
    @JvmStatic
    external fun abiVersion(): Int

    /** No-op - forces the native library to load eagerly. */
    @JvmStatic
    external fun init()

    // -- Dialog creation (returns a handle for reuse) --

    /**
     * Create a file picker dialog config stored in native memory.
     * @return An opaque registry ID, not a pointer, to pass to [showFileDialog] / [destroyDialog].
     */
    @JvmStatic
    external fun createFileDialog(
        title: String?,
        initialDirectory: String?,
        extensions: Array<String>?,
        multiple: Boolean,
        parentWindow: Long,
    ): Long

    /**
     * Create a directory picker dialog config stored in native memory.
     * @return A handle to pass to [showDirectoryDialog] / [destroyDialog].
     */
    @JvmStatic
    external fun createDirectoryDialog(
        title: String?,
        initialDirectory: String?,
        parentWindow: Long,
    ): Long

    /**
     * Create a save-file dialog config stored in native memory.
     * @return A handle to pass to [showSaveDialog] / [destroyDialog].
     */
    @JvmStatic
    external fun createSaveDialog(
        title: String?,
        initialDirectory: String?,
        defaultName: String?,
        extension: String?,
        parentWindow: Long,
    ): Long

    // -- Show dialog --

    /**
     * Show a file picker dialog using a previously created handle.
     * @return Array of selected file paths, or empty array if cancelled.
     */
    @JvmStatic
    external fun showFileDialog(handle: Long): Array<String>

    /**
     * Show a directory picker dialog using a previously created handle.
     * @return Selected directory path, or null if cancelled.
     */
    @JvmStatic
    external fun showDirectoryDialog(handle: Long): String?

    /**
     * Show a save-file dialog using a previously created handle.
     * @return Selected save path, or null if cancelled.
     */
    @JvmStatic
    external fun showSaveDialog(handle: Long): String?

    @JvmStatic
    external fun acquireParent(owner: Window): Long

    @JvmStatic
    external fun showParentedDialog(handle: Long, parent: Long, request: PickerParentRequest): Array<String>

    @JvmStatic
    external fun releaseParent(parent: Long)

    // -- Cleanup --

    /**
     * Free the native memory for a dialog config.
     * Must be called when the dialog is no longer needed.
     */
    @JvmStatic
    external fun destroyDialog(handle: Long)
}
