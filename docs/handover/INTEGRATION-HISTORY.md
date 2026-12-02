# Main/migration/Showcase integration review

Neither migration nor Showcase has been merged to current main. This table lists the exact main-only changes to reconcile. It does not certify patch equivalence. Read the original range on the target clone. Preserve author history and review equivalent independently accepted behavior.

## Main-only source history (36)

| SHA | Subject | Shape |
| --- | --- | --- |
| [a2c48c0b9ebf](https://github.com/NativeCmpKit/NativeCmpKit/commit/a2c48c0b9ebf3524192e680ecd4becc1f2880bb8) | Point installation instructions at the published preview | ordinary commit |
| [6fac2815a6e3](https://github.com/NativeCmpKit/NativeCmpKit/commit/6fac2815a6e3e7cdb1d1d5dd5259ac59e8663eaa) | Automate immutable NativeCmpKit Maven releases from main tags | ordinary commit |
| [0c03e94881b7](https://github.com/NativeCmpKit/NativeCmpKit/commit/0c03e94881b78e6805b5199f543f34677a950ede) | Port the verified Foundation read and desktop cookie fixes | ordinary commit |
| [ad72a719d61a](https://github.com/NativeCmpKit/NativeCmpKit/commit/ad72a719d61abf7a3d68250fe2bfe520d26d3574) | Run the WebView consumer on the Android 23 API floor | ordinary commit |
| [8c81447629b5](https://github.com/NativeCmpKit/NativeCmpKit/commit/8c81447629b5277af84343dc6a72fa7b90019d72) | Run reused-artifact checks and separate the Swift app module | ordinary commit |
| [375a2b98d73d](https://github.com/NativeCmpKit/NativeCmpKit/commit/375a2b98d73d219865c7dc32dc640969ea7e3208) | Install hosted WebView runtime prerequisites and verify prior artifacts | ordinary commit |
| [46336efe95e2](https://github.com/NativeCmpKit/NativeCmpKit/commit/46336efe95e2462077d00ae6cee575ac54279166) | Use patched OpenJFX for published desktop WebView verification | ordinary commit |
| [5582c5aa76a3](https://github.com/NativeCmpKit/NativeCmpKit/commit/5582c5aa76a3cdc6f3010bfd1420b28d7f2de770) | Verify Kira WebView with independent platform consumers | ordinary commit |
| [e63bbcc3f4a2](https://github.com/NativeCmpKit/NativeCmpKit/commit/e63bbcc3f4a2f89f7153836ce743a69da264bc82) | Verify experimental consumers and preserve renamed repository integrations | ordinary commit |
| [7bce64361b4d](https://github.com/NativeCmpKit/NativeCmpKit/commit/7bce64361b4d3bf0d99cf1440fea5892ff141e7f) | Bind native Maven artifacts to portable source and notice inputs | ordinary commit |
| [80584cc67fa0](https://github.com/NativeCmpKit/NativeCmpKit/commit/80584cc67fa085e1e7095216920863f204cc6b22) | Migrate NativeCmpKit to modular Kira publications | ordinary commit |
| [ede70d74fd7b](https://github.com/NativeCmpKit/NativeCmpKit/commit/ede70d74fd7bbf979e720ba3f4f7e130eb7bbf0a) | Prepare portable nativeCmpkit desktop publications | ordinary commit |
| [4e700e589119](https://github.com/NativeCmpKit/NativeCmpKit/commit/4e700e589119c19a9dbefdde28c02a99854627a0) | Let bar button items carry a VoiceOver label and the navigation bar a tint | ordinary commit |
| [2c40aeb0f1e8](https://github.com/NativeCmpKit/NativeCmpKit/commit/2c40aeb0f1e83763c3678f75d95ae02d1e31f86a) | Anchor action sheets only where UIKit presents them as popovers | ordinary commit |
| [56f24f91e8bc](https://github.com/NativeCmpKit/NativeCmpKit/commit/56f24f91e8bc4da4df37eb9e4b7e28cab7baddc4) | Let alert buttons receive taps when outside-tap dismissal is enabled | ordinary commit |
| [f56bfa8b65f0](https://github.com/NativeCmpKit/NativeCmpKit/commit/f56bfa8b65f014ecc64aa1f2ab9ea7fb8f9af91c) | Anchor iPad action sheets, omit empty alert text, allow no selected tab | ordinary commit |
| [cdd8f700d676](https://github.com/NativeCmpKit/NativeCmpKit/commit/cdd8f700d67630f50ec46bb39c7b68c6313c7738) | Fix iOS menu presentation version check and alert dismissal lifecycle | ordinary commit |
| [c2eeec65a0bf](https://github.com/NativeCmpKit/NativeCmpKit/commit/c2eeec65a0bfd8d03f0b3a7e27c3f97b4542f0f6) | Merge pull request #178 from Apdelrahman1911/fix/ui007-bounded-range-highlights | merge |
| [3857eb2d7725](https://github.com/NativeCmpKit/NativeCmpKit/commit/3857eb2d7725aece129a731cef043147a000270c) | Align native deselection assertion with range restart policy | ordinary commit |
| [b5e7307304dc](https://github.com/NativeCmpKit/NativeCmpKit/commit/b5e7307304dce273425fbe80b838408a6bd3b3c6) | Align range testing guide with six controlled UIKit methods | ordinary commit |
| [9897883469b1](https://github.com/NativeCmpKit/NativeCmpKit/commit/9897883469b143ebb57c6999600cec5d201aa25f) | Fix range test initialization and document iOS 16.2 availability | ordinary commit |
| [bd422486fca0](https://github.com/NativeCmpKit/NativeCmpKit/commit/bd422486fca052dd39c67866f924e65ec39aecf8) | Fix Cupertino icon glyph semantics (#177) | merge |
| [79c345c3799b](https://github.com/NativeCmpKit/NativeCmpKit/commit/79c345c3799bffa1e2ccd679d966504fec16d93d) | fix(ui): bound iOS range highlights to the visible calendar window | ordinary commit |
| [efbbb73d3c57](https://github.com/NativeCmpKit/NativeCmpKit/commit/efbbb73d3c575224233226f5bba0d85c1a974242) | Merge PR #176: validate native resource provenance before packaging | merge |
| [7a1ce028ce66](https://github.com/NativeCmpKit/NativeCmpKit/commit/7a1ce028ce663c5f973ef67622ad1af25f57f51b) | test(icons): assert button actions in both semantics trees | ordinary commit |
| [7c6e565b2d7f](https://github.com/NativeCmpKit/NativeCmpKit/commit/7c6e565b2d7fcd045b971b1e67be2d3bfb86c53a) | Merge pull request #175 from Apdelrahman1911/fix/io015-desktop-mime | merge |
| [167cba0d4d91](https://github.com/NativeCmpKit/NativeCmpKit/commit/167cba0d4d91d948e8464755469ab719d0be0a07) | Hide Cupertino font glyph text from icon accessibility | ordinary commit |
| [b720dd61803e](https://github.com/NativeCmpKit/NativeCmpKit/commit/b720dd61803ed7970ed70167f8c5cf2e79967466) | Validate native resource manifests before desktop packaging | ordinary commit |
| [c95dc7acafb4](https://github.com/NativeCmpKit/NativeCmpKit/commit/c95dc7acafb4cdc6479729a675ccaede581a0ac8) | Fix desktop MIME filters for modern images and unsupported types | ordinary commit |
| [43e2a8d3a72e](https://github.com/NativeCmpKit/NativeCmpKit/commit/43e2a8d3a72edd6cf7afa524a529c0fefd7b4b10) | Merge pull request #174 from Apdelrahman1911/issue57-coil-streaming | merge |
| [3b5d67a9a5ce](https://github.com/NativeCmpKit/NativeCmpKit/commit/3b5d67a9a5ce80bab290482c4b4b81cc8caca371) | IO-021: fix streaming adapter imports and cancellation coverage | ordinary commit |
| [a3ae6cb9f767](https://github.com/NativeCmpKit/NativeCmpKit/commit/a3ae6cb9f767e90d73c7be77f8e2459c14db365d) | IO-021: stream KmpFile fetches with a bounded owned adapter | ordinary commit |
| [b839c5cfa696](https://github.com/NativeCmpKit/NativeCmpKit/commit/b839c5cfa69679443996ca7911171d013547aff2) | Merge pull request #173 from Apdelrahman1911/issue141-bitmap-conversion-ownership | merge |
| [69e56d96b948](https://github.com/NativeCmpKit/NativeCmpKit/commit/69e56d96b94856db6c00d66fb14b5bd14d264dad) | Fix bitmap ownership failure allocation expectations | ordinary commit |
| [93ce928534b6](https://github.com/NativeCmpKit/NativeCmpKit/commit/93ce928534b63201184a93af4a15fe2df0b0ecba) | Add bitmap conversion ownership and pixel contract tests | ordinary commit |
| [a94504142994](https://github.com/NativeCmpKit/NativeCmpKit/commit/a945041429946ea778ed605592a42b4acc741276) | Fix CoreGraphics ownership in UIImage bitmap conversion | ordinary commit |

## Main most recent first-parent merge entries

| SHA | Subject | Shape |
| --- | --- | --- |
| [c2eeec65a0bf](https://github.com/NativeCmpKit/NativeCmpKit/commit/c2eeec65a0bfd8d03f0b3a7e27c3f97b4542f0f6) | Merge pull request #178 from Apdelrahman1911/fix/ui007-bounded-range-highlights | merge |
| [bd422486fca0](https://github.com/NativeCmpKit/NativeCmpKit/commit/bd422486fca052dd39c67866f924e65ec39aecf8) | Fix Cupertino icon glyph semantics (#177) | merge |
| [efbbb73d3c57](https://github.com/NativeCmpKit/NativeCmpKit/commit/efbbb73d3c575224233226f5bba0d85c1a974242) | Merge PR #176: validate native resource provenance before packaging | merge |
| [7c6e565b2d7f](https://github.com/NativeCmpKit/NativeCmpKit/commit/7c6e565b2d7fcd045b971b1e67be2d3bfb86c53a) | Merge pull request #175 from Apdelrahman1911/fix/io015-desktop-mime | merge |
| [43e2a8d3a72e](https://github.com/NativeCmpKit/NativeCmpKit/commit/43e2a8d3a72edd6cf7afa524a529c0fefd7b4b10) | Merge pull request #174 from Apdelrahman1911/issue57-coil-streaming | merge |
| [b839c5cfa696](https://github.com/NativeCmpKit/NativeCmpKit/commit/b839c5cfa69679443996ca7911171d013547aff2) | Merge pull request #173 from Apdelrahman1911/issue141-bitmap-conversion-ownership | merge |
| [af388bd3ad03](https://github.com/NativeCmpKit/NativeCmpKit/commit/af388bd3ad0325b2afdd8c0149cb7ff6f24c5da6) | Merge pull request #549 from kevinguitar/adaptive-clickable-long-click | merge |
| [a903a20fbe71](https://github.com/NativeCmpKit/NativeCmpKit/commit/a903a20fbe71c67fedc3e158d70f573c4f67e8b1) | Merge pull request #550 from kevinguitar/enable-gradle-parallel-sync | merge |
| [dcc2cf93f42c](https://github.com/NativeCmpKit/NativeCmpKit/commit/dcc2cf93f42cba76117e52ea5ac9f9ca0a4bc7fe) | Merge pull request #546 from MohamedRejeb/0.14.x | merge |
| [02f1a383023e](https://github.com/NativeCmpKit/NativeCmpKit/commit/02f1a383023e50b3d40b338b327103a7533c65f7) | Merge pull request #545 from MohamedRejeb/feat/kmpfile-streaming-source | merge |
| [c9d10a18e1d0](https://github.com/NativeCmpKit/NativeCmpKit/commit/c9d10a18e1d03999717767fbdc7981b29fd1d3b2) | Merge pull request #544 from MohamedRejeb/feat/date-range-picker | merge |
| [1de1360d978b](https://github.com/NativeCmpKit/NativeCmpKit/commit/1de1360d978bbe75dba0926634b762af5d24a1a4) | Merge pull request #543 from MohamedRejeb/feat/compact-date-picker | merge |

## Development most recent first-parent merge entries

| SHA | Subject | Shape |
| --- | --- | --- |
| [af388bd3ad03](https://github.com/NativeCmpKit/NativeCmpKit/commit/af388bd3ad0325b2afdd8c0149cb7ff6f24c5da6) | Merge pull request #549 from kevinguitar/adaptive-clickable-long-click | merge |
| [a903a20fbe71](https://github.com/NativeCmpKit/NativeCmpKit/commit/a903a20fbe71c67fedc3e158d70f573c4f67e8b1) | Merge pull request #550 from kevinguitar/enable-gradle-parallel-sync | merge |
| [dcc2cf93f42c](https://github.com/NativeCmpKit/NativeCmpKit/commit/dcc2cf93f42cba76117e52ea5ac9f9ca0a4bc7fe) | Merge pull request #546 from MohamedRejeb/0.14.x | merge |
| [02f1a383023e](https://github.com/NativeCmpKit/NativeCmpKit/commit/02f1a383023e50b3d40b338b327103a7533c65f7) | Merge pull request #545 from MohamedRejeb/feat/kmpfile-streaming-source | merge |
| [c9d10a18e1d0](https://github.com/NativeCmpKit/NativeCmpKit/commit/c9d10a18e1d03999717767fbdc7981b29fd1d3b2) | Merge pull request #544 from MohamedRejeb/feat/date-range-picker | merge |
| [1de1360d978b](https://github.com/NativeCmpKit/NativeCmpKit/commit/1de1360d978bbe75dba0926634b762af5d24a1a4) | Merge pull request #543 from MohamedRejeb/feat/compact-date-picker | merge |
| [0e601976af00](https://github.com/NativeCmpKit/NativeCmpKit/commit/0e601976af00b934600403f0cc6ffa1db4df176e) | Merge pull request #542 from MohamedRejeb/fix/nav-host-state-restore | merge |
| [e535b7a59347](https://github.com/NativeCmpKit/NativeCmpKit/commit/e535b7a59347875a468d261e44049bf601315c5e) | Merge pull request #541 from MohamedRejeb/fix/date-picker-selectable-dates | merge |
| [e8d01be36ce7](https://github.com/NativeCmpKit/NativeCmpKit/commit/e8d01be36ce7644871bdbd471bb00523fb0b0785) | Merge pull request #540 from MohamedRejeb/fix/desktop-native-lib-cache-collision | merge |
| [a1fc1000b6a4](https://github.com/NativeCmpKit/NativeCmpKit/commit/a1fc1000b6a4f3290eb250eb6d1389864335de85) | Merge pull request #539 from MohamedRejeb/fix/alert-dialog-single-button | merge |
| [866204721d14](https://github.com/NativeCmpKit/NativeCmpKit/commit/866204721d146e992ea4d804b2a12d67a889605a) | Merge pull request #533 from MohamedRejeb/release/0.13.0 | merge |
| [2513134c6847](https://github.com/NativeCmpKit/NativeCmpKit/commit/2513134c6847763a2adad7fd9d0ce97ccca9b3ba) | Merge pull request #532 from MohamedRejeb/0.12.x | merge |

## Showcase most recent first-parent merge entries

| SHA | Subject | Shape |
| --- | --- | --- |
| [c2eeec65a0bf](https://github.com/NativeCmpKit/NativeCmpKit/commit/c2eeec65a0bfd8d03f0b3a7e27c3f97b4542f0f6) | Merge pull request #178 from Apdelrahman1911/fix/ui007-bounded-range-highlights | merge |
| [bd422486fca0](https://github.com/NativeCmpKit/NativeCmpKit/commit/bd422486fca052dd39c67866f924e65ec39aecf8) | Fix Cupertino icon glyph semantics (#177) | merge |
| [efbbb73d3c57](https://github.com/NativeCmpKit/NativeCmpKit/commit/efbbb73d3c575224233226f5bba0d85c1a974242) | Merge PR #176: validate native resource provenance before packaging | merge |
| [7c6e565b2d7f](https://github.com/NativeCmpKit/NativeCmpKit/commit/7c6e565b2d7fcd045b971b1e67be2d3bfb86c53a) | Merge pull request #175 from Apdelrahman1911/fix/io015-desktop-mime | merge |
| [43e2a8d3a72e](https://github.com/NativeCmpKit/NativeCmpKit/commit/43e2a8d3a72edd6cf7afa524a529c0fefd7b4b10) | Merge pull request #174 from Apdelrahman1911/issue57-coil-streaming | merge |
| [b839c5cfa696](https://github.com/NativeCmpKit/NativeCmpKit/commit/b839c5cfa69679443996ca7911171d013547aff2) | Merge pull request #173 from Apdelrahman1911/issue141-bitmap-conversion-ownership | merge |
| [af388bd3ad03](https://github.com/NativeCmpKit/NativeCmpKit/commit/af388bd3ad0325b2afdd8c0149cb7ff6f24c5da6) | Merge pull request #549 from kevinguitar/adaptive-clickable-long-click | merge |
| [a903a20fbe71](https://github.com/NativeCmpKit/NativeCmpKit/commit/a903a20fbe71c67fedc3e158d70f573c4f67e8b1) | Merge pull request #550 from kevinguitar/enable-gradle-parallel-sync | merge |
| [dcc2cf93f42c](https://github.com/NativeCmpKit/NativeCmpKit/commit/dcc2cf93f42cba76117e52ea5ac9f9ca0a4bc7fe) | Merge pull request #546 from MohamedRejeb/0.14.x | merge |
| [02f1a383023e](https://github.com/NativeCmpKit/NativeCmpKit/commit/02f1a383023e50b3d40b338b327103a7533c65f7) | Merge pull request #545 from MohamedRejeb/feat/kmpfile-streaming-source | merge |
| [c9d10a18e1d0](https://github.com/NativeCmpKit/NativeCmpKit/commit/c9d10a18e1d03999717767fbdc7981b29fd1d3b2) | Merge pull request #544 from MohamedRejeb/feat/date-range-picker | merge |
| [1de1360d978b](https://github.com/NativeCmpKit/NativeCmpKit/commit/1de1360d978bbe75dba0926634b762af5d24a1a4) | Merge pull request #543 from MohamedRejeb/feat/compact-date-picker | merge |
