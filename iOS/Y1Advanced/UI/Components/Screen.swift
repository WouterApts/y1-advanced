import SwiftUI
import UIKit

/// The screen's height in points, as Compose's `LocalConfiguration.screenHeightDp`.
@MainActor
func screenHeight() -> CGFloat {
    let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
    return scene?.screen.bounds.height ?? 800
}

/// A light tick, as Android's CLOCK_TICK haptic.
@MainActor
func tickHaptic() { UISelectionFeedbackGenerator().selectionChanged() }

/// A firmer tap, as Android's LONG_PRESS / CONFIRM haptics.
@MainActor
func confirmHaptic() { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }

/// Kotlin's `"$float"` for whole and fractional values: "2", "2.5", "−3".
func levelText(_ value: Float, _ unit: String) -> String {
    let size = abs(value)
    let digits = size.truncatingRemainder(dividingBy: 1) == 0 ? "\(Int(size))" : "\(size)"
    return (value < 0 ? "−" : "") + digits + unit
}
