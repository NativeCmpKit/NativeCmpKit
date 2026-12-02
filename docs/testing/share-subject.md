# Share subjects (NATIVE-034, issue #150)

iOS passes a non-null subject through each activity item's subject selector. Text,
URLs and file URLs keep their original values and order. A null subject leaves the
activity items unwrapped. An empty subject is passed through as an empty string.

On JS and Wasm, the Web Share API receives the subject as `ShareData.title`.
A null subject omits the property and an empty subject produces `title: ""`.
File sharing passes the original browser `File` objects, preserving their names,
MIME types and order. The clipboard fallback carries only the text or URL.
Receiving activities and browsers decide how to use the subject or title.

| Suite | Source methods | Coverage |
| --- | ---: | --- |
| `ShareActivityItemsTest` | 12 | Text, URL, one file and multiple files with a supplied, null or empty subject. Checks the UIKit placeholder, item and subject selectors for Mail and an unspecified activity. Compares NSURL values rather than wrapper identity. |
| `WebShareSubjectTest` | 14 per browser target | The same payload variants through the production dispatcher, plus fixture restoration after success and assertion failure. Checks own payload fields and original file identity and order. |

Browser fixtures temporarily own the `navigator.share` and `navigator.canShare`
properties and restore their prior descriptors on exit. Each intercepted share
returns a pending promise for synchronous inspection. The existing promise tests
exercise settlement separately. The iOS suite calls selectors on an unpresented
controller. Real Mail composition and delivery require separate testing.

PR #179 recorded 14 passing payload tests per browser target in run 42693431968,
attempt 1. That run's iOS job passed six methods and failed six on Objective-C
wrapper-identity assertions. The port includes the Foundation URL value comparison
from commit `937acf905`. Those results apply to the original branch and revision.
