import SwiftUI

/// The small menu behind the ⋮ button of a drill card or a training. iOS shows it as its own context menu.
struct ActionMenu<Items: View>: View {
    var label = "More"
    var tint: Color? = nil
    @ViewBuilder let items: () -> Items
    @Environment(\.palette) private var palette

    var body: some View {
        Menu {
            items()
        } label: {
            Icon(.moreVert)
                .frame(width: 48, height: 48)
                .contentShape(Rectangle())
        }
        // Keep non-destructive menu icons neutral instead of inheriting the red app AccentColor; destructive items stay red.
        .tint(palette.onSurface)
        .foregroundStyle(tint.map { AnyShapeStyle($0) } ?? AnyShapeStyle(.foreground))
        .accessibilityLabel(label)
    }
}

struct ActionMenuItem: View {
    let label: String
    let icon: AppIcon
    var destructive = false
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button(role: destructive ? .destructive : nil, action: action) {
            Label {
                Text(label)
            } icon: {
                if let image = icon.menuImage { image }
            }
        }
        .tint(destructive ? nil : palette.onSurface)
    }
}

/// A long press opens the same centred dialog for drill and training cards: the name, the actions and Cancel.
struct CardActionsDialog<Items: View>: View {
    let name: String
    var section: String? = nil
    let dismiss: () -> Void
    @ViewBuilder let items: () -> Items
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    VStack(alignment: .leading, spacing: 0) {
                        if let section {
                            Text(section).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant)
                            FittedTitle(title: name, scale: 0.9).foregroundStyle(palette.onSurface)
                                .accessibilityAddTraits(.isHeader)
                        } else {
                            Text(name).textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface).lineLimit(2)
                                .accessibilityAddTraits(.isHeader)
                        }
                    }
                    .padding(EdgeInsets(top: 0, leading: 24, bottom: 10, trailing: 24))
                    VStack(alignment: .leading, spacing: 0) { items() }.padding(.horizontal, 12)
                }
            }
            .scrollBounceBehavior(.basedOnSize)
            .fixedSize(horizontal: false, vertical: true)
            HStack {
                Spacer()
                DialogDismissButton("Cancel", action: dismiss)
            }
            .padding(.trailing, 16)
            .padding(.top, 8)
        }
        .padding(.top, 20)
        .padding(.bottom, 8)
        .frame(minWidth: 280, maxWidth: 560)
        .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surface))
        .padding(.horizontal, 24)
    }
}

/// One row of a `CardActionsDialog`, laid out like Material's menu item.
struct CardActionItem: View {
    let label: String
    let icon: AppIcon
    var destructive = false
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = destructive ? palette.primary : palette.onSurface
        Button(action: action) {
            HStack(spacing: 12) {
                Icon(icon).foregroundStyle(destructive ? palette.primary : palette.onSurfaceVariant)
                Text(label).textStyle(Typo.labelLarge.with { $0.size = 14 }).foregroundStyle(ink)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Lines up with the action labels, after the item's 12 point inset, 24 point icon and 12 point gap.
struct ActionGroupDivider: View {
    @Environment(\.palette) private var palette

    var body: some View {
        Rectangle().fill(palette.outlineVariant.opacity(0.65)).frame(height: 1)
            .padding(.leading, 48).padding(.trailing, 12)
    }
}

/// One action of a card's hold-down dialog.
struct CardAction {
    let label: String
    let icon: AppIcon
    var destructive = false
    let run: () -> Void
}

/// The hold-down actions of a drill or training card, in a centred dialog as on Android. The system's context menu would
/// lift a copy of the card over the header and open its menu from behind an open card's 3D view.
private struct CardActionsPresenter: ViewModifier {
    @Binding var isPresented: Bool
    let name: String
    let section: String
    let actions: [CardAction]
    @State private var chosen: (() -> Void)?

    func body(content: Content) -> some View {
        content.materialDialog(isPresented: $isPresented, onDismiss: {
            // Most actions open a dialog or sheet of their own, which has to wait until this one is gone.
            let run = chosen
            chosen = nil
            run?()
        }) {
            CardActionsDialog(name: name, section: section, dismiss: { isPresented = false }) {
                ForEach(actions, id: \.label) { action in
                    if action.destructive { ActionGroupDivider() }
                    CardActionItem(label: action.label, icon: action.icon, destructive: action.destructive) {
                        chosen = action.run
                        isPresented = false
                    }
                }
            }
        }
    }
}

extension View {
    func cardActions(isPresented: Binding<Bool>, name: String, section: String, _ actions: [CardAction]) -> some View {
        modifier(CardActionsPresenter(isPresented: isPresented, name: name, section: section, actions: actions))
    }
}
