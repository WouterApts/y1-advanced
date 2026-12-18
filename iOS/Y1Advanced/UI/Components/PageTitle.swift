import SwiftUI

/// A page's title row with its back button. A `section` page shows the section above a title that shrinks to fit two
/// lines; `titleScale` shrinks it further, and `actionGap` keeps it clear of `action`.
struct PageTitle<Badge: View, Action: View>: View {
    let title: String
    let back: () -> Void
    var section: String? = nil
    var onTitleClick: (() -> Void)? = nil
    var titleScale: CGFloat = 1
    var actionGap: CGFloat = 0
    @ViewBuilder var titleBadge: () -> Badge
    @ViewBuilder var action: () -> Action
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 0) {
            IconButton(.arrowBack, "Back", action: back)
            VStack(alignment: .leading, spacing: 0) {
                if let section {
                    Text(section).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant)
                }
                titleRow
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Spacer().frame(width: actionGap)
            action()
        }
        .padding(.trailing, 12)
        .padding(.bottom, section != nil ? 6 : 0)
        .frame(minHeight: 58)
    }

    @ViewBuilder private var titleRow: some View {
        let row = HStack(spacing: 10) {
            if section == nil {
                Text(title)
                    .textStyle(Typo.headlineSmall)
                    .lineLimit(1)
                    .minimumScaleFactor(0.65)
                    .truncationMode(.tail)
            } else {
                FittedTitle(title: title, scale: titleScale)
            }
            titleBadge()
        }
        if let onTitleClick {
            Button(action: onTitleClick) { row.contentShape(Rectangle()) }
                .buttonStyle(.plain)
                .accessibilityHint("Rename")
        } else {
            row
        }
    }
}

extension PageTitle where Badge == EmptyView {
    init(title: String, back: @escaping () -> Void, section: String? = nil, onTitleClick: (() -> Void)? = nil,
         titleScale: CGFloat = 1, actionGap: CGFloat = 0, @ViewBuilder action: @escaping () -> Action) {
        self.init(title: title, back: back, section: section, onTitleClick: onTitleClick, titleScale: titleScale,
                  actionGap: actionGap, titleBadge: { EmptyView() }, action: action)
    }
}

extension PageTitle where Badge == EmptyView, Action == EmptyView {
    init(title: String, back: @escaping () -> Void, section: String? = nil) {
        self.init(title: title, back: back, section: section, titleBadge: { EmptyView() }, action: { EmptyView() })
    }
}

/// The largest of the page title sizes that fits in two lines; lines sit a little closer when it wraps.
struct FittedTitle: View {
    let title: String
    var scale: CGFloat = 1

    var body: some View {
        let styles = Typo.pageTitles.map { $0.scaled(scale) }
        ViewThatFits(in: .vertical) {
            ForEach(styles.indices, id: \.self) { i in
                Text(title).textStyle(styles[i]).lineLimit(2).fixedSize(horizontal: false, vertical: true)
            }
            Text(title).textStyle(styles.last!).lineLimit(2).truncationMode(.tail)
        }
        .frame(maxHeight: (styles.first?.lineHeight ?? 28) * 2 + 4)
    }
}

/// The header band: the surface colour behind the title, reaching up under the status bar.
struct HeaderBand: ViewModifier {
    var showDivider = false
    @Environment(\.palette) private var palette

    func body(content: Content) -> some View {
        content.background {
            palette.surface
                .ignoresSafeArea(edges: .top)
                .overlay(alignment: .bottom) {
                    if showDivider { palette.outlineVariant.opacity(0.7).frame(height: 1) }
                }
        }
    }
}

extension View {
    func headerBand(showDivider: Bool = false) -> some View { modifier(HeaderBand(showDivider: showDivider)) }
}

struct Caption: View {
    let text: Text
    @Environment(\.palette) private var palette

    init(_ text: String) { self.text = Text(text) }
    init(_ text: Text) { self.text = text }

    var body: some View {
        text.textStyle(Typo.bodySmall).foregroundStyle(palette.onSurfaceVariant)
    }
}
