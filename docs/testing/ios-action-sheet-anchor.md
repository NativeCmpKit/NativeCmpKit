# iOS action-sheet popover anchor (#29 / UI-013, PR #180)

Supply `LocalAlertDialogIosPopoverAnchor` to an adaptive dialog on iOS.
`AlertDialogIosPopoverAnchor.ViewRect` takes a rectangle local to the source
view. A null rectangle reads the view's current bounds. A `BarButton` source
uses a UIKit bar item already installed in the presenter's window. Missing or
invalid sources fall back to the presenter center. The alert style uses UIKit's
own presentation delegate.

Action-sheet anchors refresh before native presentation, on property changes and
during owned UIKit reposition callbacks. A view/rect reposition writes both
in/out values together. A bar item uses UIKit's own geometry. Only the current
presentation and popover controllers can deliver dismissal through the owner.
Choosing an action permits the action dismissal even when outside dismissal is
disabled. The action reports once and the dismissal clears owned references.

Run `NativePopoverAnchorTest` in the UIKit application harness. The PR #180
regression checks that a foreign controller and a separate controller for the
same alert cannot borrow dismissal privileges, before or after the action. It
checks policy on the genuine controller, then observes callback counts and
delegate cleanup after dismissal. For device qualification, exercise bar and
view anchors on regular-width iPad and compact iPhone, including rotation,
split view, changing bounds, source removal and outside dismissal.
