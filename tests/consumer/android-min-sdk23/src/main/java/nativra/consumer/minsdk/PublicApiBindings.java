package nativra.consumer.minsdk;

import io.github.nativra.io.KmpFile;
import io.github.nativra.picker.FileSaverLauncher;
import io.github.nativra.share.ShareLauncher;
import io.github.nativra.ui.web.WebViewState;

/** javac must resolve actual published API types while assembling a minSdk 23 APK. */
public final class PublicApiBindings {
    public static Class<?>[] exportedTypes() {
        return new Class<?>[] { KmpFile.class, FileSaverLauncher.class, ShareLauncher.class, WebViewState.class };
    }
}
