import SwiftUI

/// Compose's FlowRow: items left to right, wrapping onto new lines, each line's items centred vertically.
struct FlowLayout: Layout {
    var spacing: CGFloat = 6
    var lineSpacing: CGFloat = 6
    /// Where each line sits: `.center` centres lines, as `Arrangement.spacedBy(_, CenterHorizontally)`.
    var alignment: HorizontalAlignment = .leading
    /// When set, a line with room to spare widens its gaps up to this, and the layout takes the whole width offered.
    var maxSpacing: CGFloat? = nil

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) -> CGSize {
        let rows = arrange(proposal.width ?? .infinity, subviews)
        let width = rows.map(\.width).max() ?? 0
        let height = rows.map(\.height).reduce(0, +) + lineSpacing * CGFloat(max(0, rows.count - 1))
        if maxSpacing != nil, let offered = proposal.width, offered.isFinite { return CGSize(width: offered, height: height) }
        return CGSize(width: proposal.width.map { min($0, width) } ?? width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) {
        var y = bounds.minY
        for row in arrange(bounds.width, subviews) {
            var x = switch alignment {
            case .center: bounds.minX + (bounds.width - row.width) / 2
            case .trailing: bounds.maxX - row.width
            default: bounds.minX
            }
            var gap = spacing
            if let maxSpacing, row.items.count > 1 {
                let spare = bounds.width - row.width
                gap = min(maxSpacing, spacing + max(0, spare) / CGFloat(row.items.count - 1))
            }
            for index in row.items {
                let size = subviews[index].sizeThatFits(.unspecified)
                subviews[index].place(at: CGPoint(x: x, y: y + (row.height - size.height) / 2), proposal: .init(size))
                x += size.width + gap
            }
            y += row.height + lineSpacing
        }
    }

    private struct Row { var items: [Int] = []; var width: CGFloat = 0; var height: CGFloat = 0 }

    private func arrange(_ room: CGFloat, _ subviews: Subviews) -> [Row] {
        var rows: [Row] = []
        var row = Row()
        for (i, view) in subviews.enumerated() {
            let size = view.sizeThatFits(.unspecified)
            let needed = row.items.isEmpty ? size.width : row.width + spacing + size.width
            if !row.items.isEmpty && needed > room {
                rows.append(row)
                row = Row()
            }
            row.width = row.items.isEmpty ? size.width : row.width + spacing + size.width
            row.height = max(row.height, size.height)
            row.items.append(i)
        }
        if !row.items.isEmpty { rows.append(row) }
        return rows
    }
}

/// The width of `text` in `style`, for layouts that fold before they place anything.
func textWidth(_ text: String, _ style: TextStyle) -> CGFloat {
    ceil((text as NSString).size(withAttributes: [.font: style.uiFont, .kern: style.tracking]).width)
}
