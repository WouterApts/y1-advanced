import SwiftUI

private let SearchWidth: CGFloat = 188
private let SearchClosed: CGFloat = 48
private let SearchAnimationDuration = 0.22

/// A search button in a page title that opens into a field. It closes again when it loses focus while empty. On a narrow
/// screen the field takes the room there is, so the title beside it keeps its size.
struct SearchField: View {
    @Binding var text: String
    let description: String
    var onOpenChange: (Bool) -> Void = { _ in }
    @State private var open = false
    @FocusState private var focused: Bool

    var body: some View {
        SearchPill(progress: open ? 1 : 0, text: $text, description: description, focused: $focused, open: open)
            .frame(height: 48)
            .overlay {
                if !open {
                    Button {
                        setOpen(true)
                        focused = true
                    } label: {
                        Color.clear.frame(width: SearchClosed, height: 48).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(description)
                    .transition(.identity)
                }
            }
            .layoutPriority(1)
            .onAppear {
                if !text.isEmpty {
                    open = true
                    onOpenChange(true)
                }
            }
            .onChange(of: focused) { _, now in
                if !now && text.isEmpty { setOpen(false) }
            }
            .onDisappear { if focused { focused = false; dismissKeyboard() } }
    }

    private func setOpen(_ now: Bool) {
        guard open != now else { return }
        withAnimation(.fastOutSlowIn(duration: SearchAnimationDuration)) {
            open = now
            onOpenChange(now)
        }
    }
}

/// Continuously interpolates the pill width, icon scale, fill and text opacity from one `progress` value, as Android's
/// `SearchField` does, so the single search icon glides cleanly from the button to the pill's leading edge.
private struct SearchPill: View, Animatable {
    var progress: CGFloat
    @Binding var text: String
    let description: String
    var focused: FocusState<Bool>.Binding
    let open: Bool
    @Environment(\.palette) private var palette

    nonisolated var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        let width = SearchClosed + (SearchWidth - SearchClosed) * progress
        let contentAlpha = max(0, (progress - 0.25) / 0.75)
        let active = open || progress > 0.001
        HStack(spacing: 6) {
            Icon(.search, size: 24)
                .scaleEffect(1 - (1 - 20.0 / 24.0) * progress)
                .foregroundStyle(palette.onSurfaceVariant)
                .allowsHitTesting(false)
            if active {
                TextField("", text: $text, prompt: Text("Search").foregroundColor(palette.onSurfaceVariant))
                    .textStyle(Typo.bodyLarge)
                    .foregroundStyle(palette.onSurface)
                    .focused(focused)
                    .submitLabel(.search)
                    .onSubmit { focused.wrappedValue = false }
                    .autocorrectionDisabled()
                    .accessibilityLabel(description)
                    .frame(minWidth: 0, maxWidth: .infinity, alignment: .leading)
                    .opacity(contentAlpha)
                    .allowsHitTesting(open)
                if !text.isEmpty {
                    Button { text = "" } label: { Icon(.close, size: 18).frame(width: 36, height: 36) }
                        .buttonStyle(.plain)
                        .foregroundStyle(palette.onSurfaceVariant)
                        .opacity(contentAlpha)
                        .accessibilityLabel("Clear search")
                }
            }
        }
        .padding(.leading, 12)
        .padding(.trailing, active ? 4 : 12)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .frame(height: 44)
        .background(Capsule().fill(palette.surfaceContainerHigh.opacity(progress)))
        .clipShape(Capsule())
        .frame(minWidth: SearchClosed, maxWidth: width, alignment: .trailing)
    }
}
