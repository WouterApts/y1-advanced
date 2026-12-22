import SwiftUI

/// Material's snackbar: one message at a time at the foot of the screen, with an optional action.
@MainActor
@Observable
final class SnackbarHost {
    struct Message: Identifiable, Equatable {
        let id = UUID()
        let text: String
        let action: String?
    }

    private(set) var current: Message?
    @ObservationIgnored private var resume: CheckedContinuation<Bool, Never>?

    /// Shows `text` for `millis`, replacing any message on show. True when the action was tapped.
    @discardableResult
    func showBrief(_ text: String, action: String? = nil, millis: Int = 2000) async -> Bool {
        dismiss()
        let message = Message(text: text, action: action)
        current = message
        return await withCheckedContinuation { continuation in
            resume = continuation
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(millis))
                if current?.id == message.id { dismiss() }
            }
        }
    }

    func performAction() { finish(true) }
    func dismiss() { finish(false) }

    private func finish(_ acted: Bool) {
        current = nil
        resume?.resume(returning: acted)
        resume = nil
    }
}

struct SnackbarView: View {
    let host: SnackbarHost
    @Environment(\.palette) private var palette

    var body: some View {
        VStack {
            Spacer()
            if let message = host.current {
                HStack(spacing: 8) {
                    Text(message.text).textStyle(Typo.bodyMedium).foregroundStyle(palette.inverseOnSurface)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if let action = message.action {
                        TextButton(action, color: palette.inversePrimary) { host.performAction() }
                    }
                }
                .padding(.leading, 16)
                .padding(.trailing, message.action == nil ? 16 : 8)
                .frame(minHeight: 48)
                .background(RoundedRectangle(cornerRadius: 4).fill(palette.inverseSurface))
                .shadow(color: .black.opacity(0.2), radius: 6, y: 3)
                .padding(12)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .id(message.id)
            }
        }
        .animation(.easeOut(duration: 0.2), value: host.current)
    }
}

/// SlideUpOverlay: shows `item` sliding up a sixth of its height and fading in; it keeps the last item while leaving.
struct SlideUpOverlay<Item, Content: View>: View {
    let item: Item?
    @ViewBuilder let content: (Item, Bool) -> Content
    @State private var last = Last()
    /// Whether the item is on screen, sliding in or out included.
    @State private var onScreen = false
    @State private var visible = false

    /// The newest item. It is not observed: the overlay already draws again for every new item.
    private final class Last { var item: Item? }

    var body: some View {
        if let item { let _ = last.item = item }
        ZStack {
            if let current = item ?? (onScreen ? last.item : nil) {
                content(current, item != nil)
                    .contentShape(Rectangle())
                    .onTapGesture {}
                    .allowsHitTesting(item != nil)
                    .accessibilityAddTraits(.isModal)
                    .modifier(SlideFraction(fraction: visible ? 0 : 1 / 6, opacity: visible ? 1 : 0))
            }
        }
        .onChange(of: item != nil, initial: true) { _, present in
            if present {
                onScreen = true
                visible = false
                withAnimation(.fastOutSlowIn(duration: 0.22)) { visible = true }
            } else if onScreen {
                withAnimation(.fastOutSlowIn(duration: 0.18)) { visible = false }
                Task { @MainActor in
                    try? await Task.sleep(for: .milliseconds(200))
                    if item == nil { onScreen = false }
                }
            }
        }
    }
}

private struct SlideFraction: ViewModifier {
    let fraction: CGFloat
    let opacity: Double

    func body(content: Content) -> some View {
        content.visualEffect { effect, proxy in
            effect.offset(y: proxy.size.height * fraction)
        }
        .opacity(opacity)
    }
}
