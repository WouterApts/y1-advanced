import SwiftUI

/// A page's title row with its back button. A `section` page shows the section above a title that shrinks to fit two
/// lines; `titleScale` shrinks it further, and `actionGap` keeps it clear of `action`. A `fixedTitle` keeps its size and
/// leaves the actions what remains, for a page whose search field opens beside it.
struct PageTitle<Badge: View, Action: View>: View {
    let title: String
    let back: () -> Void
    var section: String? = nil
    var onTitleClick: (() -> Void)? = nil
    var titleScale: CGFloat = 1
    var actionGap: CGFloat = 0
    var fixedTitle = false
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
                    .fixedSize(horizontal: fixedTitle, vertical: false)
                    .minimumScaleFactor(fixedTitle ? 1 : 0.65)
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
         titleScale: CGFloat = 1, actionGap: CGFloat = 0, fixedTitle: Bool = false,
         @ViewBuilder action: @escaping () -> Action) {
        self.init(title: title, back: back, section: section, onTitleClick: onTitleClick, titleScale: titleScale,
                  actionGap: actionGap, fixedTitle: fixedTitle, titleBadge: { EmptyView() }, action: action)
    }
}

extension PageTitle where Badge == EmptyView, Action == EmptyView {
    init(title: String, back: @escaping () -> Void, section: String? = nil) {
        self.init(title: title, back: back, section: section, titleBadge: { EmptyView() }, action: { EmptyView() })
    }
}

/// One line where the title fits at full or a slightly smaller size, so it does not wrap for a few points. Otherwise
/// the largest of the page title sizes that fits in two lines.
struct FittedTitle: View {
    let title: String
    var scale: CGFloat = 1
    @State private var width: CGFloat = 0

    var body: some View {
        let styles = Typo.pageTitles.map { $0.scaled(scale) }
        ViewThatFits(in: .horizontal) {
            Text(title).textStyle(styles[0]).lineLimit(1)
            Text(title).textStyle(styles[0].scaled(0.92)).lineLimit(1)
            Text(title).textStyle(styles[0].scaled(0.85)).lineLimit(1)
            Text(title).textStyle(twoLineStyle(styles)).lineLimit(2).truncationMode(.tail)
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        }
    }

    private func twoLineStyle(_ styles: [TextStyle]) -> TextStyle {
        guard width > 0 else { return styles[0] }
        return styles.first { !measureText(title, $0, width: width, maxLines: 2).overflow } ?? styles[styles.count - 1]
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

    /// Keeps `scrolled` true while this scroll view is away from its top, for the divider under the page's header.
    func marksScrolled(_ scrolled: Binding<Bool>) -> some View {
        onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, now in
            scrolled.wrappedValue = now
        }
    }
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
