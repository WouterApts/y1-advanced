import SwiftUI

private let SearchWidth: CGFloat = 188
private let SearchClosed: CGFloat = 48

/// A search button in a page title that opens into a field. It closes again when it loses focus while empty. On a narrow
/// screen the field takes the room there is, so the title beside it keeps its size.
struct SearchField: View {
    @Binding var text: String
    let description: String
    var onOpenChange: (Bool) -> Void = { _ in }
    @State private var open = false
    @FocusState private var focused: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack(alignment: .trailing) {
            if open {
                HStack(spacing: 8) {
                    Icon(.search, size: 20).foregroundStyle(palette.onSurfaceVariant)
                    TextField("", text: $text, prompt: Text("Search").foregroundColor(palette.onSurfaceVariant))
                        .textStyle(Typo.bodyLarge)
                        .foregroundStyle(palette.onSurface)
                        .focused($focused)
                        .submitLabel(.search)
                        .onSubmit { focused = false }
                        .autocorrectionDisabled()
                        .accessibilityLabel(description)
                    if !text.isEmpty {
                        Button { text = "" } label: { Icon(.close, size: 18).frame(width: 36, height: 36) }
                            .buttonStyle(.plain)
                            .foregroundStyle(palette.onSurfaceVariant)
                            .accessibilityLabel("Clear search")
                    } else {
                        Spacer().frame(width: 8)
                    }
                }
                .padding(.leading, 14).padding(.trailing, 4)
                .frame(height: 44)
                .background(Capsule().fill(palette.surfaceContainerHigh))
                .transition(.opacity.combined(with: .scale(scale: 0.6, anchor: .trailing)))
            } else {
                IconButton(.search, description, tint: palette.onSurfaceVariant) {
                    withAnimation(.easeOut(duration: 0.22)) { open = true }
                    focused = true
                }
            }
        }
        .frame(minWidth: SearchClosed, maxWidth: open ? SearchWidth : SearchClosed, alignment: .trailing)
        .frame(height: 48)
        .layoutPriority(1)
        .onAppear { if !text.isEmpty { open = true } }
        .onChange(of: focused) { _, now in
            if !now && text.isEmpty { withAnimation(.easeOut(duration: 0.22)) { open = false } }
        }
        .onChange(of: open) { _, now in onOpenChange(now) }
        .onDisappear { if focused { focused = false; dismissKeyboard() } }
    }
}
