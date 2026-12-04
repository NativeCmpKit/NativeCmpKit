//! Strict parent adapters. The ABI 1 creation and standalone paths remain separate.
use crate::{
    catch_panic_and_throw, configs, paths_to_jstring_array, registry::Registry, DialogKind,
};
use jni::objects::{GlobalRef, JClass, JObject};
use jni::sys::{jlong, jobjectArray};
use jni::{JNIEnv, JavaVM};
use std::path::PathBuf;
use std::sync::{Arc, OnceLock};

#[cfg(any(target_os = "linux", target_os = "windows"))]
mod jawt;
#[cfg(target_os = "linux")]
mod linux;
#[cfg(target_os = "macos")]
mod macos;
#[cfg(target_os = "windows")]
mod windows;
#[cfg(target_os = "linux")]
use linux as platform;
#[cfg(target_os = "macos")]
use macos as platform;
#[cfg(target_os = "windows")]
use windows as platform;

#[derive(Debug)]
enum ParentError {
    Stale,
    Unsupported(&'static str),
    Native(String),
}

type Selection = Result<Vec<PathBuf>, ParentError>;

impl From<jni::errors::Error> for ParentError {
    fn from(error: jni::errors::Error) -> Self {
        Self::Native(error.to_string())
    }
}

impl ParentError {
    fn throw(self, env: &mut JNIEnv) {
        if env.exception_check().unwrap_or(true) {
            return;
        }
        let prefix = "io/github/apdelrahman1911/nativecmpkit/picker/platform/";
        let (class, detail) = match self {
            Self::Stale => (
                format!("{prefix}NativePickerParentStale"),
                "The parent window changed or the request was retired".to_owned(),
            ),
            Self::Unsupported(detail) => (
                format!("{prefix}NativePickerParentUnsupported"),
                detail.to_owned(),
            ),
            Self::Native(detail) => ("java/io/IOException".to_owned(), detail),
        };
        let _ = env.throw_new(class, detail);
    }
}

struct Request {
    vm: JavaVM,
    guard: GlobalRef,
}

impl Request {
    fn require_current(&self) -> Result<(), ParentError> {
        // The callback reads only volatile JVM lease state and the coroutine Job.
        // It must never synchronously dispatch to the EDT from a native callback.
        let mut env = self.vm.attach_current_thread()?;
        if env
            .call_method(self.guard.as_obj(), "isCurrent", "()Z", &[])?
            .z()?
        {
            Ok(())
        } else {
            Err(ParentError::Stale)
        }
    }
}

fn parents() -> &'static Registry<platform::Parent> {
    static PARENTS: OnceLock<Registry<platform::Parent>> = OnceLock::new();
    PARENTS.get_or_init(Registry::new)
}

#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_acquireParent(
    mut env: JNIEnv,
    _class: JClass,
    owner: JObject,
) -> jlong {
    catch_panic_and_throw(&mut env, 0, |env| {
        let acquire = |env: &mut JNIEnv| {
            if !env
                .call_static_method("java/awt/EventQueue", "isDispatchThread", "()Z", &[])?
                .z()?
            {
                return Err(ParentError::Unsupported(
                    "Parent acquisition requires the AWT event dispatch thread",
                ));
            }
            if !env.call_method(&owner, "isDisplayable", "()Z", &[])?.z()?
                || !env.call_method(&owner, "isShowing", "()Z", &[])?.z()?
            {
                return Err(ParentError::Stale);
            }
            parents()
                .insert(platform::Parent::acquire(env, &owner)?)
                .map_err(|error| ParentError::Native(error.into()))
        };
        match acquire(env) {
            Ok(id) => id,
            Err(error) => {
                error.throw(env);
                0
            }
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_showParentedDialog(
    mut env: JNIEnv,
    _class: JClass,
    config_id: jlong,
    parent_id: jlong,
    guard: JObject,
) -> jobjectArray {
    catch_panic_and_throw(&mut env, std::ptr::null_mut(), |env| {
        let show = |env: &mut JNIEnv| -> Result<jobjectArray, ParentError> {
            let parent = parents().lease(parent_id).map_err(|_| ParentError::Stale)?;
            let config = configs()
                .lease(config_id)
                .map_err(|error| ParentError::Native(error.into()))?;
            let request = Arc::new(Request {
                vm: env.get_java_vm()?,
                guard: env.new_global_ref(&guard)?,
            });
            request.require_current()?;
            let paths = platform::show(&parent, &config, &request)?;
            request.require_current()?;
            if paths.len() > 1 && !matches!(config.kind, DialogKind::PickFiles { multiple: true }) {
                return Err(ParentError::Native(
                    "The native chooser returned multiple paths for a single selection".into(),
                ));
            }
            // Hold both registry leases through JNI result conversion.
            Ok(paths_to_jstring_array(env, &paths)?)
        };
        match show(env) {
            Ok(paths) => paths,
            Err(error) => {
                error.throw(env);
                std::ptr::null_mut()
            }
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_NativeFilePickerBridge_releaseParent(
    mut env: JNIEnv,
    _class: JClass,
    parent_id: jlong,
) {
    catch_panic_and_throw(&mut env, (), |env| {
        if let Err(error) = parents().close(parent_id) {
            ParentError::Native(error.into()).throw(env);
        }
    });
}

/// Get the concrete AWT Toolkit class without requiring Java module exports.
#[cfg(target_os = "linux")]
fn toolkit_name(env: &mut JNIEnv) -> Result<String, ParentError> {
    use jni::objects::JString;
    let toolkit = env
        .call_static_method(
            "java/awt/Toolkit",
            "getDefaultToolkit",
            "()Ljava/awt/Toolkit;",
            &[],
        )?
        .l()?;
    let class = env.get_object_class(toolkit)?;
    let name = JString::from(
        env.call_method(class, "getName", "()Ljava/lang/String;", &[])?
            .l()?,
    );
    let name = env.get_string(&name)?.into();
    Ok(name)
}
