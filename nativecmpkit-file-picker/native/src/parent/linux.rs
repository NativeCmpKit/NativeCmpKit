use super::{jawt, toolkit_name, ParentError, Request, Selection};
use crate::{DialogConfig, DialogKind};
use async_io::Timer;
use futures_lite::{future::block_on, stream::StreamExt, FutureExt};
use jni::{
    objects::{GlobalRef, JObject},
    JNIEnv,
};
use std::collections::HashMap;
use std::ffi::c_ulong;
use std::time::Duration;
use zbus::{
    zvariant::{OwnedObjectPath, OwnedValue, Value},
    Proxy,
};

const DESKTOP: &str = "org.freedesktop.portal.Desktop";
const CHOOSER: &str = "org.freedesktop.portal.FileChooser";
const REQUEST: &str = "org.freedesktop.portal.Request";
const CHECK_INTERVAL: Duration = Duration::from_millis(100);

pub(super) struct Parent {
    identifier: String,
    owner: GlobalRef,
    peer: GlobalRef,
}

impl Parent {
    pub(super) fn acquire(env: &mut JNIEnv, owner: &JObject) -> Result<Self, ParentError> {
        match toolkit_name(env)?.as_str() {
            "sun.awt.X11.XToolkit" => {
                let peer = awt_peer(env, owner)?;
                if peer.is_null() {
                    return Err(ParentError::Stale);
                }
                let identifier = jawt::with_platform_info(env, owner, |info| {
                    // JAWT_X11DrawingSurfaceInfo starts with Drawable (unsigned long).
                    // Borrow the top-level Window itself rather than a Compose render surface.
                    let xid = unsafe { *info.cast::<c_ulong>() };
                    let xid = u32::try_from(xid).map_err(|_| ParentError::Stale)?;
                    if xid == 0 {
                        return Err(ParentError::Stale);
                    }
                    Ok(format!("x11:{xid:x}"))
                })?;
                let current = awt_peer(env, owner)?;
                if !env.is_same_object(&peer, current)? {
                    return Err(ParentError::Stale);
                }
                Ok(Self {
                    identifier,
                    owner: env.new_global_ref(owner)?,
                    peer: env.new_global_ref(peer)?,
                })
            }
            // OpenJDK 17 uses XToolkit, including in a Wayland session via XWayland.
            // Never reinterpret a WLToolkit surface pointer as an XID. Loading libwayland
            // or connecting a second display does not give us ownership of AWT's surface,
            // event queue or xdg_exported_v2 lifetime. Until a toolkit-specific owned
            // export/revoke contract is implemented, native Wayland fails closed here.
            "sun.awt.wl.WLToolkit" => Err(ParentError::Unsupported(
                "This Wayland AWT runtime does not expose an owned xdg-foreign export",
            )),
            _ => Err(ParentError::Unsupported(
                "The Linux AWT toolkit has no supported parent surface",
            )),
        }
    }

    fn require_same_peer(&self, request: &Request) -> Result<(), ParentError> {
        let mut env = request.vm.attach_current_thread()?;
        env.with_local_frame(4, |env| {
            let current = awt_peer(env, self.owner.as_obj())?;
            if !env.is_same_object(self.peer.as_obj(), current)? {
                return Err(ParentError::Stale);
            }
            Ok(())
        })
    }
}

// AWT publishes the peer through Component's volatile field. The native identity
// is extracted only at EDT admission, while show checks that exact peer generation.
fn awt_peer<'local>(
    env: &mut JNIEnv<'local>,
    owner: &JObject,
) -> Result<JObject<'local>, ParentError> {
    Ok(env
        .get_field(owner, "peer", "Ljava/awt/peer/ComponentPeer;")?
        .l()?)
}

fn portal_filter_globs(extensions: &[String]) -> Vec<(u32, String)> {
    crate::filters::globs(extensions)
        .into_iter()
        .map(|glob| (0, glob))
        .collect()
}

fn valid_identifier(identifier: &str) -> bool {
    match identifier.split_once(':') {
        Some(("x11", xid)) => {
            !xid.is_empty()
                && xid.len() <= 8
                && xid.bytes().all(|b| b.is_ascii_hexdigit())
                && u32::from_str_radix(xid, 16).is_ok_and(|id| id != 0)
        }
        // The value is opaque. Preserve punctuation and padding provided by the exporter.
        Some(("wayland", token)) => {
            !token.is_empty() && token.bytes().all(|b| b.is_ascii_graphic())
        }
        _ => false,
    }
}

impl From<zbus::Error> for ParentError {
    fn from(error: zbus::Error) -> Self {
        Self::Native(format!("Desktop FileChooser portal: {error}"))
    }
}

pub(super) fn show(parent: &Parent, config: &DialogConfig, guard: &Request) -> Selection {
    block_on(show_portal(parent, config, guard))
}

async fn show_portal(parent: &Parent, config: &DialogConfig, guard: &Request) -> Selection {
    use std::os::unix::ffi::OsStrExt;
    use std::sync::atomic::{AtomicU64, Ordering};
    static NEXT: AtomicU64 = AtomicU64::new(0);

    if !valid_identifier(&parent.identifier) {
        return Err(ParentError::Stale);
    }

    // Each binding has a private connection. Closing it also retires its requests on
    // the portal if the portal disappears or fails while we are attempting Close.
    let timeout = Duration::from_secs(10);
    let connection = zbus::connection::Builder::session()?
        .method_timeout(timeout)
        .build()
        .await?;
    let sender = connection
        .unique_name()
        .ok_or_else(|| ParentError::Native("Missing portal sender".into()))?;
    let sender_path = sender.as_str().trim_start_matches(':').replace('.', "_");
    let token = format!("nativecmpkit_{}", NEXT.fetch_add(1, Ordering::Relaxed));
    let path = format!("/org/freedesktop/portal/desktop/request/{sender_path}/{token}");
    let request = Proxy::new(&connection, DESKTOP, path.as_str(), REQUEST).await?;
    // Subscribe to the predicted request path before sending, including immediate replies.
    let mut responses = request.receive_signal("Response").await?;
    let chooser = Proxy::new(
        &connection,
        DESKTOP,
        "/org/freedesktop/portal/desktop",
        CHOOSER,
    )
    .await?;
    let mut ownership = chooser.receive_owner_changed().await?;
    let mut options = HashMap::from([
        ("handle_token", Value::from(token.as_str())),
        ("modal", Value::from(true)),
    ]);
    if let Some(folder) = &config.initial_directory {
        let mut path = std::path::Path::new(folder).as_os_str().as_bytes().to_vec();
        if path.contains(&0) {
            return Err(ParentError::Native(
                "Invalid portal starting directory".into(),
            ));
        }
        path.push(0);
        options.insert("current_folder", Value::from(path));
    }
    if !config.extensions.is_empty() {
        let globs = portal_filter_globs(&config.extensions);
        options.insert("filters", Value::from(vec![("Selected types", globs)]));
    }
    let method = match &config.kind {
        DialogKind::PickFiles { multiple } => {
            options.insert("multiple", Value::from(*multiple));
            "OpenFile"
        }
        DialogKind::PickDirectory => {
            options.insert("directory", Value::from(true));
            "OpenFile"
        }
        DialogKind::SaveFile { default_name } => {
            if let Some(name) = default_name {
                options.insert("current_name", Value::from(name.as_str()));
            }
            "SaveFile"
        }
    };

    // The portal receives an XID by value. The AWT generation guards both send and
    // result delivery, and retirement requests Close while the chooser is pending.
    guard.require_current()?;
    parent.require_same_peer(guard)?;
    let actual: OwnedObjectPath = chooser
        .call(
            method,
            &(
                parent.identifier.as_str(),
                config.title.as_deref().unwrap_or(""),
                options,
            ),
        )
        .await?;
    if actual.as_str() != path {
        if let Ok(other) = Proxy::new(&connection, DESKTOP, actual.as_str(), REQUEST).await {
            let _ = other.call::<_, _, ()>("Close", &()).await;
        }
        return Err(ParentError::Native(
            "The portal did not honor the request path".into(),
        ));
    }

    loop {
        if let Err(error) = guard
            .require_current()
            .and_then(|()| parent.require_same_peer(guard))
        {
            let _ = request.call::<_, _, ()>("Close", &()).await;
            return Err(error);
        }
        enum Event<T> {
            Response(Option<T>),
            OwnerChanged(bool),
            CheckLifetime,
        }
        match async { Event::Response(responses.next().await) }
            .race(async {
                Event::OwnerChanged(ownership.next().await.is_some_and(|owner| owner.is_some()))
            })
            .race(async {
                Timer::after(CHECK_INTERVAL).await;
                Event::CheckLifetime
            })
            .await
        {
            Event::Response(Some(message)) => {
                let (code, results): (u32, HashMap<String, OwnedValue>) =
                    message.body().deserialize()?;
                return classify_response(code, results);
            }
            Event::Response(None) | Event::OwnerChanged(false) => {
                return Err(ParentError::Native(
                    "The portal disconnected before selection".into(),
                ));
            }
            // A service activated by the first call can announce its initial arrival.
            Event::OwnerChanged(true) | Event::CheckLifetime => {}
        }
    }
}

fn classify_response(code: u32, mut results: HashMap<String, OwnedValue>) -> Selection {
    match code {
        1 => Ok(Vec::new()),
        0 => {
            let uris = results
                .remove("uris")
                .ok_or_else(|| ParentError::Native("Missing portal URIs".into()))?;
            let uris = Vec::<String>::try_from(uris)
                .map_err(|_| ParentError::Native("Invalid portal URI array".into()))?;
            if uris.is_empty() {
                return Err(ParentError::Native(
                    "Empty successful portal selection".into(),
                ));
            }
            uris.iter()
                .map(|uri| {
                    url::Url::parse(uri)
                        .ok()
                        .and_then(|url| url.to_file_path().ok())
                        .ok_or_else(|| {
                            ParentError::Native(
                                "The portal returned a non-local or invalid file URI".into(),
                            )
                        })
                })
                .collect()
        }
        _ => Err(ParentError::Native(format!(
            "FileChooser portal response {code}"
        ))),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn portal_filter_payload_uses_glob_kind_zero_and_preserves_every_extension() {
        let extensions = ["webp", "avif", "heic", "heif", "svg", "nckcustom"].map(str::to_owned);
        let payload = Value::from(vec![("Selected types", portal_filter_globs(&extensions))]);
        let decoded = Vec::<(String, Vec<(u32, String)>)>::try_from(payload).unwrap();
        assert_eq!(
            decoded,
            vec![(
                "Selected types".into(),
                extensions.iter().map(|ext| (0, format!("*.{ext}"))).collect()
            )]
        );
    }

    #[test]
    fn validates_portal_parent_identifiers() {
        for good in ["x11:1", "x11:ffffFFFF", "wayland:opaque+/export=="] {
            assert!(valid_identifier(good), "{good:?}");
        }
        for bad in [
            "",
            "x11:",
            "x11:0000",
            "x11:0x123",
            "x11:100000000",
            "x11:-1",
            "wayland:",
            "wayland:a b",
            "wayland:a\0b",
            "wayland:a\nb",
            "wland:123",
        ] {
            assert!(!valid_identifier(bad), "{bad:?}");
        }
    }

    #[test]
    fn distinguishes_portal_cancellation_from_error_and_invalid_success() {
        assert!(classify_response(1, HashMap::new()).unwrap().is_empty());
        for code in [0, 2, 3, u32::MAX] {
            assert!(matches!(
                classify_response(code, HashMap::new()),
                Err(ParentError::Native(_))
            ));
        }
    }

    #[test]
    fn decodes_local_selections_and_rejects_nonlocal_uris() {
        let uris = |uri: &str| {
            HashMap::from([(
                "uris".to_owned(),
                OwnedValue::try_from(Value::from(vec![uri.to_string()])).unwrap(),
            )])
        };
        assert_eq!(
            classify_response(0, uris("file:///tmp/d%C3%A9mo%20test")).unwrap(),
            vec![std::path::PathBuf::from("/tmp/démo test")]
        );
        assert!(classify_response(0, uris("https://example.com/file")).is_err());
    }
}
