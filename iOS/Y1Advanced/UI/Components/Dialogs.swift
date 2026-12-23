import SwiftUI
import UIKit

/// Shows `dialog` over everything, sheets included, on a dimmed scrim, as Compose's Dialog window does. The system's
/// slide-up is turned off; the card fades and grows in like Material's dialog.
private struct DialogPresenter<Dialog: View>: ViewModifier {
    @Binding var isPresented: Bool
    var dismissOnScrim = true
    var onDismiss: (() -> Void)? = nil
    let dialog: () -> Dialog

    func body(content: Content) -> some View {
        content.background {
            Color.clear
                .fullScreenCover(isPresented: $isPresented, onDismiss: onDismiss) {
                    DialogScrim(dismiss: dismissOnScrim ? { isPresented = false } : nil, content: dialog)
                        .presentationBackground(.clear)
                }
                .transaction { $0.disablesAnimations = true }
        }
    }
}

private struct DialogScrim<Content: View>: View {
    let dismiss: (() -> Void)?
    @ViewBuilder let content: () -> Content
    @State private var shown = false
    @State private var keyboardHeight: CGFloat = 0

    var body: some View {
        ZStack {
            Color.black.opacity(shown ? 0.32 : 0)
                .ignoresSafeArea()
                // The first tap beside a dialog only lowers the keyboard, so typed text is not lost.
                .onTapGesture { if keyboardHeight > 0 { dismissKeyboard() } else { dismiss?() } }
            // Grouped with a fixed order: SwiftUI draws contents that are being removed behind the scrim otherwise.
            ZStack { content() }
                // Moves as one piece with the keyboard: a button that appears on the way would start at its final place.
                .geometryGroup()
                .scaleEffect(shown ? 1 : 0.92)
                .opacity(shown ? 1 : 0)
                .zIndex(1)
        }
        .modifier(KeyboardHeightObserver(height: $keyboardHeight))
        .background(DialogFadeOut())
        .onAppear { withAnimation(.easeOut(duration: 0.15)) { shown = true } }
    }
}

/// Fades a closing dialog out, as Android does. The dialog itself is gone at once, so another one can open straight away;
/// what fades is a picture of it that takes no touches.
private struct DialogFadeOut: UIViewRepresentable {
    func makeUIView(context: Context) -> UIView { Probe() }
    func updateUIView(_ view: UIView, context: Context) {}

    private final class Probe: UIView {
        override func willMove(toWindow newWindow: UIWindow?) {
            super.willMove(toWindow: newWindow)
            guard newWindow == nil, let window, let page = presentedPage else { return }
            let format = UIGraphicsImageRendererFormat.preferred()
            format.opaque = false
            let picture = UIImageView(image: UIGraphicsImageRenderer(bounds: page.bounds, format: format).image { _ in
                page.drawHierarchy(in: page.bounds, afterScreenUpdates: false)
            })
            picture.frame = page.convert(page.bounds, to: window)
            picture.isUserInteractionEnabled = false
            window.addSubview(picture)
            UIView.animate(withDuration: 0.15, delay: 0, options: .curveEaseIn) {
                picture.alpha = 0
            } completion: { _ in
                picture.removeFromSuperview()
            }
        }

        private var presentedPage: UIView? {
            var next: UIResponder? = self
            while let responder = next {
                if let controller = responder as? UIViewController, controller.presentingViewController != nil,
                   controller.parent == nil { return controller.view }
                next = responder.next
            }
            return nil
        }
    }
}

extension View {
    func materialDialog<D: View>(isPresented: Binding<Bool>, dismissOnScrim: Bool = true, onDismiss: (() -> Void)? = nil,
                                 @ViewBuilder _ dialog: @escaping () -> D) -> some View {
        modifier(DialogPresenter(isPresented: isPresented, dismissOnScrim: dismissOnScrim, onDismiss: onDismiss, dialog: dialog))
    }

    func materialDialog<Item, D: View>(item: Binding<Item?>, dismissOnScrim: Bool = true,
                                       @ViewBuilder _ dialog: @escaping (Item) -> D) -> some View {
        let shown = Binding(get: { item.wrappedValue != nil }, set: { if !$0 { item.wrappedValue = nil } })
        return materialDialog(isPresented: shown, dismissOnScrim: dismissOnScrim) {
            if let value = item.wrappedValue { dialog(value) }
        }
    }
}

/// Material 3's AlertDialog: a 28 point card with a title, a body and buttons at the end. Its colour is Material's
/// surfaceContainerHigh unless `container` says otherwise, as Android's `containerColor`.
struct AlertDialog<Body: View, Buttons: View>: View {
    var title: String?
    var container: Color? = nil
    @ViewBuilder var text: () -> Body
    @ViewBuilder var buttons: () -> Buttons
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let title {
                Text(title).textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                    .padding(.bottom, 16)
                    .accessibilityAddTraits(.isHeader)
            }
            text()
                .textStyle(Typo.bodyMedium)
                .foregroundStyle(palette.onSurfaceVariant)
            HStack(spacing: 8) {
                Spacer(minLength: 0)
                buttons()
            }
            // Compose pads each 40 dp dialog button to a 48 dp touch target, which spaces the row out.
            .frame(minHeight: 48)
            // Laid over the row's empty start, so it moves nothing when it comes and goes.
            .overlay(alignment: .leading) { HideKeyboardButton().padding(.leading, -12) }
            .padding(.top, 24)
        }
        .padding(24)
        .frame(minWidth: 280, maxWidth: 560)
        .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous)
            .fill(container ?? palette.surfaceContainerHigh))
        // Android's platform dialog window leaves about 45 dp each side on a phone.
        .padding(.horizontal, DialogSideMargin)
    }
}

/// Shows while the keyboard is up and lowers it. A note's Return key starts a new line, and iOS shows no keyboard toolbar in a
/// dialog, so there is no other button for it.
struct HideKeyboardButton: View {
    @State private var keyboardHeight: CGFloat = 0
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack {
            if keyboardHeight > 0 {
                IconButton(.keyboardHide, "Hide keyboard", tint: palette.onSurfaceVariant) { dismissKeyboard() }
            }
        }
        .modifier(KeyboardHeightObserver(height: $keyboardHeight))
    }
}

/// The scrolling part of a dialog with text fields. It is as tall as its content, up to `limit`, and shorter where the
/// keyboard leaves no room, so the dialog's title and buttons stay in view. A `fixedSize` scroll view would not shrink.
struct DialogScroll<Content: View>: View {
    var limit: CGFloat = .infinity
    @ViewBuilder let content: () -> Content
    @State private var contentHeight: CGFloat?
    @State private var keyboardHeight: CGFloat = 0
    @State private var hidden = HiddenEnds()
    @Environment(\.palette) private var palette

    /// Whether content is scrolled out of sight above and below.
    private struct HiddenEnds: Equatable {
        var above = false, below = false
    }

    var body: some View {
        ScrollView {
            content().onGeometryChange(for: CGFloat.self) { $0.size.height } action: { contentHeight = $0 }
        }
        .frame(maxHeight: min(limit, contentHeight ?? .infinity))
        .onScrollGeometryChange(for: HiddenEnds.self) {
            HiddenEnds(above: $0.visibleRect.minY > 1, below: $0.visibleRect.maxY < $0.contentSize.height - 1)
        } action: { hidden = $1 }
        .overlay(alignment: .top) { if hidden.above { fade(from: .bottom, to: .top) } }
        .overlay(alignment: .bottom) { if hidden.below { fade(from: .top, to: .bottom) } }
        // With the keyboard up a drag always moves the content, so it can pull the keyboard down.
        .scrollBounceBehavior(keyboardHeight > 0 ? .always : .basedOnSize)
        .scrollDismissesKeyboard(.interactively)
        .modifier(KeyboardHeightObserver(height: $keyboardHeight))
    }

    private func fade(from start: UnitPoint, to end: UnitPoint) -> some View {
        LinearGradient(easedColors: [palette.surface.opacity(0), palette.surface], startPoint: start, endPoint: end)
            .frame(height: 20)
            .allowsHitTesting(false)
    }
}

/// The space beside an AlertDialog, measured from Android's dialog window on a 411 dp wide phone.
let DialogSideMargin: CGFloat = 45

extension AlertDialog where Body == EmptyView {
    init(title: String, container: Color? = nil, @ViewBuilder buttons: @escaping () -> Buttons) {
        self.init(title: title, container: container, text: { EmptyView() }, buttons: buttons)
    }
}

/// A Material filled button for dialogs.
struct FilledButton: View {
    let label: String
    var enabled = true
    let action: () -> Void
    @Environment(\.palette) private var palette

    init(_ label: String, enabled: Bool = true, action: @escaping () -> Void) {
        self.label = label; self.enabled = enabled; self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(label).textStyle(Typo.materialLabel)
                .oneLineButtonText()
                .padding(.horizontal, 24)
                .frame(minHeight: 40)
                .foregroundStyle(enabled ? palette.onPrimary : palette.onSurface.opacity(0.38))
                .background(Capsule().fill(enabled ? palette.primary : palette.onSurface.opacity(0.12)))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

/// How many characters before the limit the count appears.
private let CountFrom = 10

/// A Material outlined text field: a 4 point outline whose label floats into the border once the field has focus or
/// text. When `selectAllOnFocus` is set, focusing the field selects its text, as the Android dialogs preselect names.
struct OutlinedTextField: View {
    let label: String
    @Binding var text: String
    var isError = false
    var supporting: String? = nil
    var placeholder: String? = nil
    var autofocus = false
    var selectAllOnFocus = false
    var leading: AppIcon? = nil
    var onSubmit: () -> Void = {}
    var maxLength: Int? = nil
    /// Shows "length / maxLength" under the field once the text is near the limit, unless `supporting` takes the line.
    var showsCount = false
    @State private var selectionHandles = SelectionHandles()
    @FocusState private var focused: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        let raised = focused || !text.isEmpty
        let stroke = isError ? palette.error : focused ? palette.primary : palette.outline
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 12) {
                if let leading { Icon(leading).foregroundStyle(palette.onSurfaceVariant) }
                TextField("", text: $text, prompt: placeholder.map { Text($0).foregroundStyle(palette.onSurfaceVariant) })
                    .textStyle(Typo.bodyLarge)
                    .foregroundStyle(palette.onSurface)
                    .textInputAutocapitalization(.sentences)
                    .submitLabel(.done)
                    .focused($focused)
                    .onSubmit(onSubmit)
                    .tint(isError ? palette.error : palette.primary)
                    .onChange(of: text) { old, new in
                        // An older text that is already longer can still be shortened.
                        if let maxLength, new.count > maxLength, new.count > old.count {
                            text = old.count > maxLength ? old : String(new.prefix(maxLength))
                        }
                    }
                if !text.isEmpty && leading == .search {
                    Button { text = "" } label: { Icon(.close) }
                        .buttonStyle(.plain)
                        .foregroundStyle(palette.onSurfaceVariant)
                        .accessibilityLabel("Clear search")
                }
            }
            .padding(.horizontal, 16)
            .frame(minHeight: 56)
            .overlay {
                RoundedRectangle(cornerRadius: 4).strokeBorder(stroke, lineWidth: focused || isError ? 2 : 1)
            }
            .overlay(alignment: .topLeading) {
                if !label.isEmpty {
                    Text(label)
                        .textStyle(raised ? Typo.bodySmall.with { $0.size = 12 } : Typo.bodyLarge)
                        .foregroundStyle(isError ? palette.error : focused ? palette.primary : palette.onSurfaceVariant)
                        .padding(.horizontal, 4)
                        .background(raised ? palette.surface : .clear)
                        .offset(x: 12, y: raised ? -8 : 17)
                        .allowsHitTesting(false)
                        .animation(.easeOut(duration: 0.15), value: raised)
                }
            }
            .contentShape(Rectangle())
            .onTapGesture { focused = true }
            if let supporting {
                Text(supporting).textStyle(Typo.bodySmall.with { $0.size = 12 })
                    .foregroundStyle(isError ? palette.error : palette.onSurfaceVariant)
                    .padding(.horizontal, 16)
            } else if showsCount, let maxLength, text.count >= maxLength - CountFrom {
                Text("\(text.count) / \(maxLength)").textStyle(Typo.bodySmall.with { $0.size = 12 })
                    .foregroundStyle(palette.onSurfaceVariant)
                    .frame(maxWidth: .infinity, alignment: .trailing)
                    .padding(.horizontal, 16)
            }
        }
        .padding(.top, 8)
        .onAppear { if autofocus { focused = true } }
        .onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { note in
            guard selectAllOnFocus, let field = note.object as? UITextField else { return }
            selectionHandles.field = field
            DispatchQueue.main.async { field.selectAll(nil) }
        }
        .onGeometryChange(for: Bool.self) { field in
            guard let visible = field.bounds(of: .scrollView) else { return true }
            return visible.minY <= HandleInset && visible.maxY >= field.size.height - HandleInset
        } action: { selectionHandles.show($0) }
    }
}

/// How much of a field can scroll away before the handles of its selected text would stick out.
private let HandleInset: CGFloat = 8

/// Hides the round handles of a field's selected text while the field is scrolled out of view. iOS draws them above
/// everything, so a scroll view does not cut them off. The text stays selected.
@MainActor
private final class SelectionHandles {
    weak var field: UITextField?

    func show(_ shown: Bool) {
        guard let field, field.isFirstResponder else { return }
        for case let selection as UITextSelectionDisplayInteraction in field.interactions { selection.isActivated = shown }
    }
}
