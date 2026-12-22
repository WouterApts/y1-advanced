import SwiftUI

/// The raised finish of the app's buttons: a soft vertical gradient, a light rim fading downwards, and a small
/// press scale. Grey buttons shade downwards instead of catching light at the top.
struct RaisedButtonStyle: ButtonStyle {
    var fill: Color
    var content: Color
    var radius: CGFloat = Radius.medium
    var grey = false
    var edge: (width: CGFloat, color: Color)? = nil
    var padding = EdgeInsets(top: 10, leading: 24, bottom: 10, trailing: 24)
    var minHeight: CGFloat = 40
    var circle = false
    @Environment(\.palette) private var palette
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = circle ? AnyShape(Capsule()) : AnyShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
        let rim = palette.buttonRim
        let gradient = grey ? [fill, buttonShade(fill)] : [palette.buttonSheen(fill), fill]
        return configuration.label
            .oneLineButtonText()
            .foregroundStyle(enabled ? content : palette.onSurface.opacity(0.38))
            .padding(padding)
            .frame(minHeight: minHeight)
            .background {
                if enabled {
                    shape.fill(LinearGradient(easedColors: gradient, startPoint: .top, endPoint: .bottom))
                } else {
                    shape.fill(palette.onSurface.opacity(0.12))
                }
            }
            .overlay {
                if let edge {
                    shape.stroke(edge.color, lineWidth: edge.width)
                } else if enabled {
                    // AnyShape has no strokeBorder: a 1 pt stroke inset by half its width draws the same border.
                    shape.stroke(LinearGradient(easedColors: [rim, rim.opacity(0.15)], startPoint: .top, endPoint: .bottom),
                                 lineWidth: 1)
                        .padding(0.5)
                }
            }
            .contentShape(shape)
            .scaleEffect(configuration.isPressed && enabled ? 0.97 : 1)
            .animation(.easeOut(duration: configuration.isPressed ? 0.065 : 0.1), value: configuration.isPressed)
    }
}

/// A small press scale, instead of a highlight, for buttons that draw their own finish.
struct PressScaleStyle: ButtonStyle {
    var scale: CGFloat = 0.97

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .animation(.easeOut(duration: configuration.isPressed ? 0.065 : 0.1), value: configuration.isPressed)
    }
}

extension View {
    /// A button's text stays on one line. Where the button is too narrow it shrinks, down to 80 % of its size, and only
    /// then is cut off.
    func oneLineButtonText() -> some View { lineLimit(1).minimumScaleFactor(0.8).truncationMode(.tail) }
}

func buttonHeight(_ large: Bool) -> CGFloat { large ? 64 : 54 }

/// Two buttons side by side in a bottom bar: as tall as one large button, so the bar keeps its height.
let BarButtonHeight = buttonHeight(true)

private func buttonText(_ large: Bool) -> TextStyle { large ? Typo.labelLarge.with { $0.size = 22 } : Typo.labelLarge }

/// A button icon; a large button sets it in a faint circle.
private struct ButtonIcon: View {
    let icon: AppIcon?
    let large: Bool

    var body: some View {
        if let icon {
            if large {
                Icon(icon)
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(.foreground.opacity(0.17)))
                Spacer().frame(width: 10)
            } else {
                Icon(icon, size: 18)
                Spacer().frame(width: 8)
            }
        }
    }
}

struct ColouredButton<Label: View>: View {
    let action: () -> Void
    let fill: Color
    let content: Color
    var radius: CGFloat = Radius.medium
    var padding = EdgeInsets(top: 10, leading: 24, bottom: 10, trailing: 24)
    var minHeight: CGFloat = 40
    var circle = false
    /// Stretches the button itself, as Android's `Modifier.weight(1f)` or `fillMaxWidth()`. A frame added outside only
    /// widens the space around the drawn button.
    var fillWidth = false
    @ViewBuilder let label: () -> Label

    var body: some View {
        Button(action: action) { HStack(spacing: 0) { label() }.frame(maxWidth: fillWidth ? .infinity : nil) }
            .buttonStyle(RaisedButtonStyle(fill: fill, content: content, radius: radius, padding: padding,
                                           minHeight: minHeight, circle: circle))
    }
}

struct PrimaryButton: View {
    let label: String
    let action: () -> Void
    var enabled = true
    var large = false
    var minHeight: CGFloat? = nil
    var icon: AppIcon? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            HStack(spacing: 0) {
                ButtonIcon(icon: icon, large: large)
                Text(label).textStyle(buttonText(large))
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(RaisedButtonStyle(fill: palette.primary, content: palette.onPrimary, minHeight: minHeight ?? buttonHeight(large)))
        .disabled(!enabled)
    }
}

struct CreateButton: View {
    let label: String
    let action: () -> Void
    var large = false
    var icon: AppIcon? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            HStack(spacing: 0) {
                ButtonIcon(icon: icon, large: large)
                Text(label).textStyle(buttonText(large))
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(RaisedButtonStyle(fill: palette.secondary, content: palette.onSecondary, minHeight: buttonHeight(large)))
    }
}

struct SecondaryButton: View {
    let label: String
    let action: () -> Void
    var enabled = true
    var minHeight: CGFloat = 54
    var onWash = false
    var padding = EdgeInsets(top: 10, leading: 24, bottom: 10, trailing: 24)
    var edge: (width: CGFloat, color: Color)? = nil
    var icon: AppIcon? = nil
    var fillWidth = true
    /// Shows a spinner in place of the icon while the action runs.
    var busy = false
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if busy {
                    ProgressView().controlSize(.small).tint(palette.primary).frame(width: 18, height: 18)
                } else if let icon {
                    Icon(icon, size: 18)
                }
                Text(label).textStyle(Typo.labelLarge)
            }
            .frame(maxWidth: fillWidth ? .infinity : nil)
        }
        .buttonStyle(RaisedButtonStyle(fill: onWash ? palette.surface : palette.surfaceContainerHighest,
                                       content: palette.onSurface, grey: true,
                                       edge: edge ?? (onWash ? (1, palette.outlineVariant) : nil), padding: padding,
                                       minHeight: minHeight))
        .disabled(!enabled)
    }
}

struct GreyButton<Label: View>: View {
    let action: () -> Void
    var fill: Color? = nil
    var radius: CGFloat = Radius.medium
    var edge: (width: CGFloat, color: Color)? = nil
    var padding = EdgeInsets(top: 10, leading: 24, bottom: 10, trailing: 24)
    var minHeight: CGFloat = 40
    /// Spans the width offered, as Compose's fillMaxWidth. A frame outside the button would not stretch its surface.
    var fillWidth = false
    @ViewBuilder let label: () -> Label
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) { HStack(spacing: 0) { label() }.frame(maxWidth: fillWidth ? .infinity : nil) }
            .buttonStyle(RaisedButtonStyle(fill: fill ?? palette.surfaceContainerHighest, content: palette.onSurface,
                                           radius: radius, grey: true, edge: edge, padding: padding, minHeight: minHeight))
    }
}

/// The grey button that shows a menu's current value.
struct MenuValueButton<Label: View>: View {
    let action: () -> Void
    @ViewBuilder let label: () -> Label

    var body: some View {
        GreyButton(action: action, radius: Radius.small, padding: EdgeInsets(top: 0, leading: 12, bottom: 0, trailing: 6),
                   minHeight: 40) {
            label().textStyle(Typo.titleSmall)
        }
        .frame(height: 40)
    }
}

/// A Material text button.
struct TextButton: View {
    let label: String
    var color: Color? = nil
    var enabled = true
    let action: () -> Void
    @Environment(\.palette) private var palette

    init(_ label: String, color: Color? = nil, enabled: Bool = true, action: @escaping () -> Void) {
        self.label = label; self.color = color; self.enabled = enabled; self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(label).textStyle(Typo.materialLabel)
                .oneLineButtonText()
                .padding(.horizontal, 12)
                .frame(minHeight: 40)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(enabled ? (color ?? palette.primary) : palette.onSurface.opacity(0.38))
        .disabled(!enabled)
    }
}

/// A dialog's dismiss button: a text button in the quieter variant colour.
struct DialogDismissButton: View {
    let label: String
    let action: () -> Void
    @Environment(\.palette) private var palette

    init(_ label: String, action: @escaping () -> Void) { self.label = label; self.action = action }

    var body: some View { TextButton(label, color: palette.onSurfaceVariant, action: action) }
}

/// A round icon button with a 48 point touch target, as Material's IconButton.
struct IconButton: View {
    let icon: AppIcon
    let label: String
    var size: CGFloat = 24
    var tint: Color? = nil
    let action: () -> Void

    init(_ icon: AppIcon, _ label: String, size: CGFloat = 24, tint: Color? = nil, action: @escaping () -> Void) {
        self.icon = icon; self.label = label; self.size = size; self.tint = tint; self.action = action
    }

    var body: some View {
        Button(action: action) {
            Icon(icon, size: size)
                .frame(width: 48, height: 48)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(tint.map { AnyShapeStyle($0) } ?? AnyShapeStyle(.foreground))
        .accessibilityLabel(label)
    }
}

/// Material's checkbox, for a row that toggles as a whole.
struct CheckboxMark: View {
    let checked: Bool
    let fill: Color
    let mark: Color
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 2)
                .strokeBorder(checked ? fill : palette.onSurfaceVariant, lineWidth: 2)
                .background(RoundedRectangle(cornerRadius: 2).fill(checked ? fill : .clear))
                .frame(width: 18, height: 18)
            if checked { Icon(.check, size: 14).foregroundStyle(mark) }
        }
    }
}

/// A bottom action, at most 600 points wide.
struct BottomAction<Content: View>: View {
    @ViewBuilder let content: () -> Content

    var body: some View {
        content()
            .frame(maxWidth: 600)
            .frame(maxWidth: .infinity)
            .padding(EdgeInsets(top: 18, leading: 18, bottom: 2, trailing: 18))
    }
}

/// A [BottomAction] over the bottom of a list that scrolls on underneath it. Its fill is a little see-through, so the
/// list shows faintly behind it, unless `seeThrough` is off. `onHeight` gets its height, which the list needs as extra
/// bottom padding to scroll its last item clear of it.
struct FloatingBottomAction<Content: View>: View {
    var seeThrough = true
    var onHeight: (CGFloat) -> Void = { _ in }
    @ViewBuilder let content: () -> Content
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            Divider().overlay(palette.outlineVariant.opacity(0.7))
            BottomAction(content: content)
        }
        .background(palette.washFoot.opacity(seeThrough ? 0.8 : 1).ignoresSafeArea(edges: .bottom))
        .contentShape(Rectangle())
        .onTapGesture {}
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { onHeight($0) }
    }
}
