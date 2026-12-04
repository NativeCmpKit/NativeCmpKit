package nativecmpkit.consumer.minsdk;

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile;
import io.github.apdelrahman1911.nativecmpkit.picker.FileSaverLauncher;
import io.github.apdelrahman1911.nativecmpkit.share.ShareLauncher;
import io.github.apdelrahman1911.nativecmpkit.ui.web.WebViewState;

/** javac must resolve actual published API types while assembling a minSdk 23 APK. */
public final class PublicApiBindings {
    public static Class<?>[] exportedTypes() {
        return new Class<?>[] { KmpFile.class, FileSaverLauncher.class, ShareLauncher.class, WebViewState.class };
    }
}
