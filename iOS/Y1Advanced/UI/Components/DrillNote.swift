import SwiftUI

/// A field shaped like an outlined text field that runs an action instead of taking text, such as the tags or the
/// note of a drill before it has one.
struct OutlinedActionField<Content: View>: View {
    let label: String
    let icon: AppIcon
    let action: () -> Void
    var hint: String? = nil
    var description: String? = nil
    @ViewBuilder let content: () -> Content
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                content()
                Spacer(minLength: 0)
                Icon(icon).foregroundStyle(palette.onSurfaceVariant)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .frame(minHeight: 56)
            .overlay(RoundedRectangle(cornerRadius: 4).strokeBorder(palette.outline, lineWidth: 1))
            .overlay(alignment: .topLeading) {
                // Keep the label on the outline even when the action is "Add".
                Text(label).textStyle(Typo.bodySmall.with { $0.size = 12 }).foregroundStyle(palette.onSurfaceVariant)
                    .padding(.horizontal, 4).background(palette.surface).offset(x: 12, y: -8)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(.top, 8)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description ?? label)
        .accessibilityHint(hint ?? "")
        .accessibilityAddTraits(.isButton)
    }
}

/// A drill's note: an outlined field that is always four lines and scrolls beyond that, so a long note does not push the
/// dialog's buttons down.
struct DrillNoteField: View {
    @Binding var note: String
    var focus = false
    /// Told when the field gains or loses the keyboard.
    var focusChanged: (Bool) -> Void = { _ in }
    @FocusState private var focused: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        let raised = focused || !note.isEmpty
        TextField("", text: $note, axis: .vertical)
            .lineLimit(4, reservesSpace: true)
            .textStyle(Typo.bodyLarge)
            .foregroundStyle(palette.onSurface)
            .textInputAutocapitalization(.sentences)
            .focused($focused)
            .tint(palette.primary)
            .padding(.horizontal, 16)
            .padding(.vertical, 16)
            .overlay {
                RoundedRectangle(cornerRadius: 4).strokeBorder(focused ? palette.primary : palette.outline,
                                                               lineWidth: focused ? 2 : 1)
            }
            .overlay(alignment: .topLeading) {
                Text("Note")
                    .textStyle(raised ? Typo.bodySmall.with { $0.size = 12 } : Typo.bodyLarge)
                    .foregroundStyle(focused ? palette.primary : palette.onSurfaceVariant)
                    .padding(.horizontal, 4)
                    .background(raised ? palette.surface : .clear)
                    .offset(x: 12, y: raised ? -8 : 17)
                    .allowsHitTesting(false)
                    .animation(.easeOut(duration: 0.15), value: raised)
            }
            .padding(.top, 8)
            .onAppear { if focus { focused = true } }
            .onChange(of: focused) { _, on in focusChanged(on) }
    }
}

/// A drill's note on a sheet of paper with its bottom corner folded.
struct DrillNoteDialog: View {
    let name: String
    let note: String
    let dismiss: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(name).textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface).lineLimit(2)
                .accessibilityAddTraits(.isHeader)
                .padding(.bottom, 16)
            ScrollView {
                Text(note).textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollIndicators(.visible)
            .fixedSize(horizontal: false, vertical: true)
            HStack {
                Spacer()
                TextButton("Close", action: dismiss)
            }
            .padding(.top, 16)
            .padding(.trailing, 4)
        }
        .padding(EdgeInsets(top: 24, leading: 24, bottom: 16, trailing: 24))
        .frame(minWidth: 280, maxWidth: 560)
        .background {
            ZStack(alignment: .bottomTrailing) {
                NotePaper(fold: NoteFoldSize).fill(palette.surface)
                NoteFlap().fill(palette.surfaceContainerHighest).frame(width: NoteFoldSize, height: NoteFoldSize)
            }
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 48)
    }
}

let NoteFoldSize: CGFloat = 26

/// A rounded card whose bottom trailing corner is cut off diagonally.
struct NotePaper: Shape {
    let fold: CGFloat

    func path(in rect: CGRect) -> Path {
        let r: CGFloat = 8
        var p = Path()
        p.move(to: CGPoint(x: rect.minX + r, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX - r, y: rect.minY))
        p.addQuadCurve(to: CGPoint(x: rect.maxX, y: rect.minY + r), control: CGPoint(x: rect.maxX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY - fold))
        p.addLine(to: CGPoint(x: rect.maxX - fold, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX + r, y: rect.maxY))
        p.addQuadCurve(to: CGPoint(x: rect.minX, y: rect.maxY - r), control: CGPoint(x: rect.minX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.minY + r))
        p.addQuadCurve(to: CGPoint(x: rect.minX + r, y: rect.minY), control: CGPoint(x: rect.minX, y: rect.minY))
        p.closeSubpath()
        return p
    }
}

/// The folded-over corner: a triangle with a rounded inner corner.
private struct NoteFlap: Shape {
    func path(in rect: CGRect) -> Path {
        let radius: CGFloat = 4
        var p = Path()
        p.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.minY + radius))
        p.addQuadCurve(to: CGPoint(x: rect.minX + radius, y: rect.minY), control: CGPoint(x: rect.minX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        p.closeSubpath()
        return p
    }
}
