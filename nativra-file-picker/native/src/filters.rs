//! One literal-extension contract for portal, COM and AppKit payloads.
//! No MIME inference belongs at this layer; unknown MIME types must fail in the JVM resolver.

pub(crate) fn validate(extensions: &[String]) -> Result<(), &'static str> {
    for extension in extensions {
        // In particular, ';' expands COMDLG_FILTERSPEC and [] expands portal globs.
        // Reject rather than broadening a custom filter on one host only.
        if extension.is_empty()
            || extension.starts_with('.')
            || extension.ends_with('.')
            || extension.chars().any(|c| {
                c.is_control()
                    || c.is_whitespace()
                    || matches!(
                        c,
                        '/' | '\\' | '*' | '?' | '[' | ']' | ';' | ':' | '{' | '}'
                    )
            })
        {
            return Err(
                "Expected literal non-empty file extensions without glob or filter separators",
            );
        }
    }
    Ok(())
}

#[cfg(any(target_os = "linux", target_os = "windows", test))]
pub(crate) fn globs(extensions: &[String]) -> Vec<String> {
    extensions
        .iter()
        .map(|extension| format!("*.{extension}"))
        .collect()
}

#[cfg(any(target_os = "windows", test))]
pub(crate) fn windows_spec(extensions: &[String]) -> Vec<u16> {
    globs(extensions)
        .join(";")
        .encode_utf16()
        .chain(std::iter::once(0))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn modern_and_custom_types_are_literal_filters_on_every_backend() {
        let extensions: Vec<_> = [
            "webp",
            "avif",
            "heic",
            "heif",
            "heics",
            "heifs",
            "svg",
            "nckcustom",
            "tar.gz",
        ]
        .into_iter()
        .map(str::to_owned)
        .collect();
        assert_eq!(validate(&extensions), Ok(()));
        assert_eq!(
            globs(&extensions),
            [
                "*.webp",
                "*.avif",
                "*.heic",
                "*.heif",
                "*.heics",
                "*.heifs",
                "*.svg",
                "*.nckcustom",
                "*.tar.gz"
            ]
        );
        let spec = windows_spec(&extensions);
        assert_eq!(spec.last(), Some(&0));
        assert_eq!(
            String::from_utf16(&spec[..spec.len() - 1]).unwrap(),
            globs(&extensions).join(";")
        );
    }

    #[test]
    fn filter_injection_and_empty_custom_entries_fail_instead_of_showing_all_files() {
        for value in [
            "",
            ".png",
            "png.",
            "png;*",
            "[ab]",
            "*",
            "?",
            "a/b",
            "a\\b",
            "x\0y",
            "x\ny",
            "image/png",
            " png",
            "{png,jpg}",
        ] {
            assert!(
                validate(&["webp".into(), value.into()]).is_err(),
                "{value:?}"
            );
        }
    }

    #[test]
    fn explicit_absence_remains_unfiltered() {
        assert_eq!(validate(&[]), Ok(()));
        assert!(globs(&[]).is_empty());
    }
}
