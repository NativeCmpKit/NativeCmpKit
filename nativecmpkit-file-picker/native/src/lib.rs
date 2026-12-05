// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
use jni::objects::{JClass, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jint, jlong, jobjectArray, jstring, JNI_TRUE};
use jni::JNIEnv;
use rfd::FileDialog;
use std::path::PathBuf;
use std::sync::{Arc, OnceLock};
mod filters;
#[cfg(test)]
mod jni_path_tests;
mod parent;
mod path_encoding;
mod registry;
use path_encoding::unicode_path;
use registry::Registry;

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

/// Convert a JString to a Rust String, returning None for null.
fn jstring_to_string(env: &mut JNIEnv, js: &JString) -> Option<String> {
    if js.is_null() {
        return None;
    }
    env.get_string(js).ok().map(|s| s.into())
}

/// Convert a Java String[] to Vec<String>, properly releasing JNI local references.
fn jstring_array_to_vec(env: &mut JNIEnv, array: &JObjectArray) -> jni::errors::Result<Vec<String>> {
    let len = env.get_array_length(array)?;
    let mut result = Vec::with_capacity(len as usize);
    for i in 0..len {
        let value = env.with_local_frame(4, |env| -> jni::errors::Result<String> {
            let object = env.get_object_array_element(array, i)?;
            if object.is_null() {
                env.throw_new(
                    "java/lang/IllegalArgumentException",
                    "A file extension must not be null",
                )?;
                return Err(jni::errors::Error::JavaException);
            }
            let string = JString::from(object);
            let value = env.get_string(&string)?.into();
            Ok(value)
        })?;
        result.push(value);
    }
    Ok(result)
}

/// Convert a Vec of paths to a Java String[], with proper error handling.
fn paths_to_jstring_array(
    env: &mut JNIEnv,
    paths: &[PathBuf],
) -> Result<jobjectArray, jni::errors::Error> {
    let string_class = env.find_class("java/lang/String")?;
    let array = env.new_object_array(paths.len() as i32, &string_class, JString::default())?;
    // Test-only weak observer of the real result array; no production JNI export/hook.
    #[cfg(test)]
    jni_path_tests::observe_array_if_requested(env, &array)?;

    for (i, path) in paths.iter().enumerate() {
        let path_str = match unicode_path(path) {
            Ok(s) => s,
            Err(message) => {
                env.throw_new("java/io/IOException", message)?;
                return Err(jni::errors::Error::JavaException);
            }
        };
        let jstr = env.new_string(path_str)?;
        env.set_object_array_element(&array, i as i32, &jstr)?;
        env.delete_local_ref(jstr)?;
    }

    Ok(array.into_raw())
}

/// Convert a path to a jstring, returning null on failure.
fn path_to_jstring(env: &mut JNIEnv, path: &std::path::Path) -> jstring {
    let s = match unicode_path(path) {
        Ok(s) => s,
        Err(message) => {
            let _ = env.throw_new("java/io/IOException", message);
            return std::ptr::null_mut();
        }
    };
    env.new_string(s)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

/// Throw a Java RuntimeException with the given message.
fn throw_runtime_exception(env: &mut JNIEnv, msg: &str) {
    // Preserve an existing JNI exception (e.g. path encoding or OutOfMemoryError).
    if !env.exception_check().unwrap_or(true) {
        let _ = env.throw_new("java/lang/RuntimeException", msg);
    }
}

/// Wrapper that catches panics and converts them to Java exceptions.
fn catch_panic_and_throw<F, T>(env: &mut JNIEnv, fallback: T, f: F) -> T
where
    F: FnOnce(&mut JNIEnv) -> T + std::panic::UnwindSafe,
{
    let env_ptr = env as *mut JNIEnv;
    match std::panic::catch_unwind(|| {
        let env = unsafe { &mut *env_ptr };
        f(env)
    }) {
        Ok(result) => result,
        Err(panic_info) => {
            let msg = if let Some(s) = panic_info.downcast_ref::<&str>() {
                format!("Native panic: {}", s)
            } else if let Some(s) = panic_info.downcast_ref::<String>() {
                format!("Native panic: {}", s)
            } else {
                "Native panic: unknown error".to_string()
            };
            throw_runtime_exception(env, &msg);
            fallback
        }
    }
}

/// ABI 1 keeps the numeric slot. Only explicit absence is representable here.
/// A raw NSView, HWND, XID or Wayland address does not carry a parent lease.
fn accepts_parent_argument(env: &mut JNIEnv, parent: jlong) -> bool {
    if parent == 0 {
        return true;
    }
    if !env.exception_check().unwrap_or(true) {
        let _ = env.throw_new(
            "java/lang/IllegalArgumentException",
            "The native picker requires explicit absence (parentWindow=0)",
        );
    }
    false
}

// ---------------------------------------------------------------------------
// Stored dialog configuration
// ---------------------------------------------------------------------------

/// The type of dialog to show.
enum DialogKind {
    PickFiles { multiple: bool },
    PickDirectory,
    SaveFile { default_name: Option<String> },
}

/// Stores dialog configuration so it can be reused across multiple show() calls.
struct DialogConfig {
    kind: DialogKind,
    title: Option<String>,
    initial_directory: Option<String>,
    extensions: Vec<String>,
}

impl DialogConfig {
    /// Build a fresh FileDialog from this stored config.
    fn build(&self) -> FileDialog {
        let mut dialog = FileDialog::new();
        // Test-only barrier inside the real builder; production has no hook or branch.
        #[cfg(test)]
        ownership_tests::pause_build_if_requested();

        if let Some(ref t) = self.title {
            dialog = dialog.set_title(t);
        }

        if let Some(ref dir) = self.initial_directory {
            dialog = dialog.set_directory(dir);
        }

        if !self.extensions.is_empty() {
            let ext_refs: Vec<&str> = self.extensions.iter().map(|s| s.as_str()).collect();
            dialog = dialog.add_filter("Selected types", &ext_refs);
        }

        if let DialogKind::SaveFile {
            default_name: Some(ref name),
        } = self.kind
        {
            dialog = dialog.set_file_name(name);
        }

        dialog
    }
}

// Config IDs are not addresses and are never recycled. A show clones its Arc under the lock.
fn configs() -> &'static Registry<DialogConfig> {
    static CONFIGS: OnceLock<Registry<DialogConfig>> = OnceLock::new();
    CONFIGS.get_or_init(Registry::new)
}

fn register_config(env: &mut JNIEnv, config: DialogConfig) -> jlong {
    if env.exception_check().unwrap_or(true) {
        return 0;
    }
    if let Err(message) = filters::validate(&config.extensions) {
        let _ = env.throw_new("java/lang/IllegalArgumentException", message);
        return 0;
    }
    match configs().insert(config) {
        Ok(handle) => handle,
        Err(message) => {
            throw_runtime_exception(env, message);
            0
        }
    }
}

fn lease_config(env: &mut JNIEnv, handle: jlong) -> Option<Arc<DialogConfig>> {
    match configs().lease(handle) {
        Ok(config) => Some(config),
        Err(message) => {
            let _ = env.throw_new("java/lang/IllegalStateException", message);
            None
        }
    }
}

// ---------------------------------------------------------------------------
// JNI exports
// ---------------------------------------------------------------------------

/// No-op — forces the native library to load.
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_init(
    _env: JNIEnv,
    _class: JClass,
) {
}

/// Non-GUI ABI handshake for both bundled and explicitly trusted external libraries.
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_abiVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    1
}

/// Create a file picker dialog config with the reserved ABI 1 parent argument (zero).
///
/// Signature: (Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;ZJ)J
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_createFileDialog(
    mut env: JNIEnv,
    _class: JClass,
    title: JString,
    initial_directory: JString,
    extensions: JObjectArray,
    multiple: jboolean,
    parent_window: jlong,
) -> jlong {
    catch_panic_and_throw(&mut env, 0, |env| {
        if !accepts_parent_argument(env, parent_window) {
            return 0;
        }
        let config = DialogConfig {
            kind: DialogKind::PickFiles {
                multiple: multiple == JNI_TRUE,
            },
            title: jstring_to_string(env, &title),
            initial_directory: jstring_to_string(env, &initial_directory),
            extensions: if extensions.is_null() {
                Vec::new()
            } else {
                match jstring_array_to_vec(env, &extensions) {
                    Ok(values) => values,
                    Err(error) => {
                        throw_runtime_exception(env, &error.to_string());
                        return 0;
                    }
                }
            },
        };
        register_config(env, config)
    })
}

/// Create a directory picker dialog config with the reserved ABI 1 parent argument (zero).
///
/// Signature: (Ljava/lang/String;Ljava/lang/String;J)J
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_createDirectoryDialog(
    mut env: JNIEnv,
    _class: JClass,
    title: JString,
    initial_directory: JString,
    parent_window: jlong,
) -> jlong {
    catch_panic_and_throw(&mut env, 0, |env| {
        if !accepts_parent_argument(env, parent_window) {
            return 0;
        }
        let config = DialogConfig {
            kind: DialogKind::PickDirectory,
            title: jstring_to_string(env, &title),
            initial_directory: jstring_to_string(env, &initial_directory),
            extensions: Vec::new(),
        };
        register_config(env, config)
    })
}

/// Create a save-file dialog config with the reserved ABI 1 parent argument (zero).
///
/// Signature: (Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;J)J
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_createSaveDialog(
    mut env: JNIEnv,
    _class: JClass,
    title: JString,
    initial_directory: JString,
    default_name: JString,
    extension: JString,
    parent_window: jlong,
) -> jlong {
    catch_panic_and_throw(&mut env, 0, |env| {
        if !accepts_parent_argument(env, parent_window) {
            return 0;
        }
        let ext = jstring_to_string(env, &extension);
        let config = DialogConfig {
            kind: DialogKind::SaveFile {
                default_name: jstring_to_string(env, &default_name),
            },
            title: jstring_to_string(env, &title),
            initial_directory: jstring_to_string(env, &initial_directory),
            extensions: ext.into_iter().filter(|e| !e.is_empty()).collect(),
        };
        register_config(env, config)
    })
}

/// Show a previously created dialog. Returns file paths (pick), directory (pick dir), or save path.
///
/// For file picker: returns String[]
/// Signature: (J)[Ljava/lang/String;
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_showFileDialog(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jobjectArray {
    catch_panic_and_throw(&mut env, std::ptr::null_mut(), |env| {
        let Some(config) = lease_config(env, handle) else {
            return std::ptr::null_mut();
        };
        let dialog = config.build();

        let paths: Vec<PathBuf> = match &config.kind {
            DialogKind::PickFiles { multiple: true } => dialog.pick_files().unwrap_or_default(),
            DialogKind::PickFiles { multiple: false } => dialog.pick_file().into_iter().collect(),
            _ => Vec::new(),
        };

        match paths_to_jstring_array(env, &paths) {
            Ok(arr) => arr,
            Err(e) => {
                throw_runtime_exception(env, &format!("Failed to create result array: {}", e));
                std::ptr::null_mut()
            }
        }
    })
}

/// Show a previously created directory dialog. Returns the path or null.
///
/// Signature: (J)Ljava/lang/String;
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_showDirectoryDialog(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    catch_panic_and_throw(&mut env, std::ptr::null_mut(), |env| {
        let Some(config) = lease_config(env, handle) else {
            return std::ptr::null_mut();
        };
        let dialog = config.build();

        match dialog.pick_folder() {
            Some(path) => path_to_jstring(env, &path),
            None => std::ptr::null_mut(),
        }
    })
}

/// Show a previously created save dialog. Returns the path or null.
///
/// Signature: (J)Ljava/lang/String;
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_showSaveDialog(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    catch_panic_and_throw(&mut env, std::ptr::null_mut(), |env| {
        let Some(config) = lease_config(env, handle) else {
            return std::ptr::null_mut();
        };
        let dialog = config.build();

        match dialog.save_file() {
            Some(path) => path_to_jstring(env, &path),
            None => std::ptr::null_mut(),
        }
    })
}

/// Acquire a native parent handle for a live AWT window on the EDT.
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_acquireParent(
    env: JNIEnv,
    _class: JClass,
    owner: JObject,
) -> jlong {
    parent::acquire_parent(env, owner)
}

/// Show a dialog parented to an acquired native window handle.
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_showParentedDialog(
    env: JNIEnv,
    _class: JClass,
    config_id: jlong,
    parent_id: jlong,
    guard: JObject,
) -> jobjectArray {
    parent::show_parented_dialog(env, config_id, parent_id, guard)
}

/// Release an acquired native parent handle.
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_releaseParent(
    env: JNIEnv,
    _class: JClass,
    parent_id: jlong,
) {
    parent::release_parent(env, parent_id)
}

/// Close an opaque configuration ID. In-flight show leases keep their config alive.
///
/// Signature: (J)V
#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_destroyDialog(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    catch_panic_and_throw(&mut env, (), |env| {
        if let Err(message) = configs().close(handle) {
            throw_runtime_exception(env, message);
        }
    })
}

#[cfg(test)]
mod ownership_tests {
    use super::{DialogConfig, DialogKind, Registry};
    use std::cell::RefCell;
    use std::sync::{Arc, Barrier};

    thread_local! {
        static BUILD_GATE: RefCell<Option<(Arc<Barrier>, Arc<Barrier>)>> = const { RefCell::new(None) };
    }

    pub(super) fn pause_build_if_requested() {
        let gate = BUILD_GATE.with(|slot| slot.borrow_mut().take());
        if let Some((entered, resume)) = gate {
            entered.wait();
            resume.wait();
        }
    }

    fn config(kind: DialogKind) -> DialogConfig {
        DialogConfig {
            kind,
            title: Some("Résumé 研究 😀".into()),
            initial_directory: Some("/not-opened/nativecmpkit".into()),
            extensions: vec!["png".into(), "heic".into(), "txt".into()],
        }
    }

    #[test]
    fn close_during_actual_dialog_build_preserves_lease_until_builder_returns() {
        let registry = Arc::new(Registry::new());
        let id = registry
            .insert(config(DialogKind::SaveFile {
                default_name: Some("研究 😀.txt".into()),
            }))
            .unwrap();
        let weak = Arc::downgrade(&registry.lease(id).unwrap());
        let entered = Arc::new(Barrier::new(2));
        let resume = Arc::new(Barrier::new(2));
        let worker = {
            let registry = registry.clone();
            let entered = entered.clone();
            let resume = resume.clone();
            std::thread::spawn(move || {
                let lease = registry.lease(id).unwrap();
                BUILD_GATE.with(|slot| *slot.borrow_mut() = Some((entered, resume)));
                // The production builder pauses after FileDialog::new, before reading
                // borrowed strings/filter/name. The other thread closes its registry ID.
                let dialog = lease.build();
                assert_eq!(lease.title.as_deref(), Some("Résumé 研究 😀"));
                assert_eq!(lease.extensions, ["png", "heic", "txt"]);
                assert!(
                    matches!(&lease.kind, DialogKind::SaveFile { default_name: Some(name) } if name == "研究 😀.txt")
                );
                drop(dialog);
                drop(lease);
            })
        };
        entered.wait();
        registry.close(id).unwrap();
        registry.close(id).unwrap();
        assert!(registry.lease(id).is_err());
        assert_eq!(
            weak.strong_count(),
            1,
            "Only the in-flight native build owns the configuration"
        );
        resume.wait();
        worker.join().unwrap();
        assert!(
            weak.upgrade().is_none(),
            "The actual configuration is freed after build returns"
        );
    }

    #[test]
    fn all_actual_configuration_kinds_are_freed_after_repeated_no_parent_builds() {
        let registry = Registry::new();
        let mut previous = 0;
        for round in 0..128 {
            let kind = match round % 4 {
                0 => DialogKind::PickFiles { multiple: false },
                1 => DialogKind::PickFiles { multiple: true },
                2 => DialogKind::PickDirectory,
                _ => DialogKind::SaveFile {
                    default_name: Some("Résumé 研究 😀.txt".into()),
                },
            };
            let id = registry.insert(config(kind)).unwrap();
            assert!(
                id > previous,
                "Opaque IDs must never alias an earlier freed configuration"
            );
            previous = id;
            let lease = registry.lease(id).unwrap();
            let weak = Arc::downgrade(&lease);
            drop(lease.build());
            registry.close(id).unwrap();
            registry.close(id).unwrap();
            assert!(registry.lease(id).is_err());
            // A held lease remains usable, with no raw parent or OS dialog opened.
            drop(lease.build());
            drop(lease);
            assert_eq!(weak.strong_count(), 0);
            assert!(weak.upgrade().is_none());
        }
    }
}
