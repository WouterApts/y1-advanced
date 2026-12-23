import SwiftUI
import UIKit

/// The screen's size in points. Nil before the app has a window scene.
@MainActor
private func screenSize() -> CGSize? {
    UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first?.screen.bounds.size
}

/// The screen's width in points, as Compose's `LocalConfiguration.screenWidthDp`.
@MainActor
func screenWidth() -> CGFloat { screenSize()?.width ?? 390 }

/// The screen's height in points, as Compose's `LocalConfiguration.screenHeightDp`.
@MainActor
func screenHeight() -> CGFloat { screenSize()?.height ?? 800 }

/// A light tick, as Android's CLOCK_TICK haptic.
@MainActor
func tickHaptic() { UISelectionFeedbackGenerator().selectionChanged() }

/// Dismisses the software keyboard if any text field is currently focused.
@MainActor
func dismissKeyboard() {
    UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
}

/// Tracks the visible software keyboard height in points so a `ScrollView` inside an `ignoresSafeArea(.keyboard)`
/// screen can still scroll its last item above the keyboard while floating bottom actions stay pinned behind it.
struct KeyboardHeightObserver: ViewModifier {
    @Binding var height: CGFloat

    func body(content: Content) -> some View {
        content
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
                guard let end = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
                height = max(0, (screenSize()?.height ?? end.maxY) - end.minY)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in
                height = 0
            }
    }
}

/// A firmer tap, as Android's LONG_PRESS / CONFIRM haptics.
@MainActor
func confirmHaptic() { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }

/// Native UIKit long-press recogniser that coexists cleanly with `UIScrollView` (unlike SwiftUI's `.onLongPressGesture`,
/// which competes with vertical scrolling). Cancels automatically on >10 pt movement or while an enclosing scroll view
/// is dragging/decelerating.
struct ScrollSafeLongPress: UIGestureRecognizerRepresentable {
    var enabled = true
    /// True from the long press until just after the finger lifts, for a button that has to ignore that tap.
    var held: Binding<Bool>? = nil
    let action: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UILongPressGestureRecognizer {
        let recognizer = UILongPressGestureRecognizer()
        recognizer.minimumPressDuration = 0.45
        recognizer.allowableMovement = 10
        recognizer.cancelsTouchesInView = true
        recognizer.isEnabled = enabled
        recognizer.delegate = context.coordinator
        return recognizer
    }

    func updateUIGestureRecognizer(_ recognizer: UILongPressGestureRecognizer, context: Context) {
        recognizer.isEnabled = enabled
    }

    func handleUIGestureRecognizerAction(_ recognizer: UILongPressGestureRecognizer, context: Context) {
        switch recognizer.state {
        case .began:
            held?.wrappedValue = true
            confirmHaptic()
            action()
        case .ended, .cancelled, .failed:
            guard let held else { return }
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(100))
                held.wrappedValue = false
            }
        default: break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            var current = gestureRecognizer.view?.superview
            while let view = current {
                if let scroll = view as? UIScrollView, scroll.isDragging || scroll.isDecelerating { return false }
                current = view.superview
            }
            return true
        }

        // A SwiftUI button tracks its own touch, and without this it would win and the long press would never start. The
        // button still sees the finger lift, so callers ignore its tap after a long press.
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
    }
}

/// A horizontal pan that leaves vertical scrolling alone. A row can reserve right swipes for the list's Copy action.
struct HorizontalPanGesture: UIGestureRecognizerRepresentable {
    var allowsRight = true
    let onChanged: (CGFloat) -> Void
    let onEnded: () -> Void
    var onCancelled: (() -> Void)? = nil

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        context.coordinator.allowsRight = allowsRight
    }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        return pan
    }

    func handleUIGestureRecognizerAction(_ recognizer: UIPanGestureRecognizer, context: Context) {
        switch recognizer.state {
        case .began, .changed:
            let translation = recognizer.translation(in: recognizer.view)
            onChanged(translation.x)
        case .ended:
            onEnded()
        case .cancelled, .failed:
            (onCancelled ?? onEnded)()
        default:
            break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var allowsRight = true

        func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            guard let pan = gestureRecognizer as? UIPanGestureRecognizer else { return true }
            let v = pan.velocity(in: pan.view)
            return (allowsRight || v.x < 0) && abs(v.x) > abs(v.y)
        }
    }
}

/// "1 drill", "2 drills".
func drillCountText(_ count: Int) -> String { count == 1 ? "1 drill" : "\(count) drills" }

extension Animation {
    /// Compose's FastOutSlowInEasing over `duration` seconds.
    static func fastOutSlowIn(duration: Double) -> Animation { .timingCurve(0.4, 0, 0.2, 1, duration: duration) }
    /// Compose's LinearOutSlowInEasing over `duration` seconds.
    static func linearOutSlowIn(duration: Double) -> Animation { .timingCurve(0, 0, 0.2, 1, duration: duration) }
}

/// Kotlin's `"$float"` for whole and fractional values: "2", "2.5", "−3".
func levelText(_ value: Float, _ unit: String) -> String {
    let size = abs(value)
    let digits = size.truncatingRemainder(dividingBy: 1) == 0 ? "\(Int(size))" : "\(size)"
    return (value < 0 ? "−" : "") + digits + unit
}
