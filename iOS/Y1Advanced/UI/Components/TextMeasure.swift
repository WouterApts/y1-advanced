import CoreText
import Synchronization
import SwiftUI
import UIKit

/// Results of text measuring, kept because a view asks for the same ones each time its body runs. A text's size depends only
/// on the key and on the system's Bold Text setting, and the cache empties when that setting changes.
final class TextCache<Key: Hashable & Sendable, Value: Sendable>: Sendable {
    private let values = Mutex<[Key: Value]>([:])
    private let limit: Int

    init(limit: Int) {
        self.limit = limit
        NotificationCenter.default.addObserver(forName: UIAccessibility.boldTextStatusDidChangeNotification, object: nil,
                                               queue: nil) { [weak self] _ in self?.clear() }
    }

    func value(_ key: Key, make: () -> Value) -> Value {
        if let known = values.withLock({ $0[key] }) { return known }
        let made = make()
        values.withLock {
            if $0.count >= limit { $0.removeAll(keepingCapacity: true) }
            $0[key] = made
        }
        return made
    }

    private func clear() { values.withLock { $0.removeAll() } }
}

private struct WidthKey: Hashable, Sendable {
    let text: String
    let style: TextStyle
}

private struct LayoutKey: Hashable, Sendable {
    let text: String
    let style: TextStyle
    let width: CGFloat
    let maxLines: Int
}

private let widthCache = TextCache<WidthKey, CGFloat>(limit: 4000)
private let layoutCache = TextCache<LayoutKey, MeasuredText>(limit: 2000)

/// How a text lays out at a width: its lines, its height, and whether it needed more than the lines allowed.
struct MeasuredText: Sendable {
    let lineCount: Int
    let height: CGFloat
    let overflow: Bool
    /// Each line's character range in the text, up to the lines allowed.
    let lineRanges: [NSRange]
}

/// Lays `text` out with TextKit, as Compose's TextMeasurer does, so a view can choose a size before it draws.
func measureText(_ text: String, _ style: TextStyle, width: CGFloat, maxLines: Int = 0) -> MeasuredText {
    layoutCache.value(LayoutKey(text: text, style: style, width: width, maxLines: maxLines)) {
        layoutText(text, style, width: width, maxLines: maxLines)
    }
}

private func layoutText(_ text: String, _ style: TextStyle, width: CGFloat, maxLines: Int) -> MeasuredText {
    let paragraph = NSMutableParagraphStyle()
    paragraph.minimumLineHeight = style.lineHeight
    paragraph.maximumLineHeight = style.lineHeight
    let storage = NSTextStorage(string: text, attributes: [.font: style.uiFont, .kern: style.tracking, .paragraphStyle: paragraph])
    let layout = NSLayoutManager()
    let container = NSTextContainer(size: CGSize(width: max(1, width), height: .greatestFiniteMagnitude))
    container.lineFragmentPadding = 0
    layout.addTextContainer(container)
    storage.addLayoutManager(layout)
    var ranges: [NSRange] = []
    var index = 0
    let glyphs = layout.numberOfGlyphs
    while index < glyphs {
        var range = NSRange()
        layout.lineFragmentRect(forGlyphAt: index, effectiveRange: &range)
        ranges.append(layout.characterRange(forGlyphRange: range, actualGlyphRange: nil))
        index = NSMaxRange(range)
    }
    let lines = max(1, ranges.count)
    let shown = maxLines > 0 ? min(lines, maxLines) : lines
    // A single word wider than the line also overflows.
    let longest = text.split(whereSeparator: \.isWhitespace).map { textWidth(String($0), style) }.max() ?? 0
    return MeasuredText(lineCount: lines, height: CGFloat(shown) * style.lineHeight,
                        overflow: (maxLines > 0 && lines > maxLines) || longest > width,
                        lineRanges: Array(ranges.prefix(shown)))
}

extension MeasuredText {
    /// Every line ends between words, unless a word is wider than the line.
    func breaksBetweenWords(_ text: String) -> Bool {
        let chars = Array(text.utf16)
        for range in lineRanges.dropLast() {
            let end = NSMaxRange(range)
            guard end > 0, end < chars.count else { continue }
            let before = Character(UnicodeScalar(chars[end - 1]) ?? " ")
            let after = Character(UnicodeScalar(chars[end]) ?? " ")
            if (before.isLetter || before.isNumber) && (after.isLetter || after.isNumber) { return false }
        }
        return true
    }
}

/// The width of `text` in `style`, for layouts that fold before they place anything.
func textWidth(_ text: String, _ style: TextStyle) -> CGFloat {
    widthCache.value(WidthKey(text: text, style: style)) {
        ceil((text as NSString).size(withAttributes: [.font: style.uiFont, .kern: style.tracking]).width)
    }
}

/// The painted bounds of one line of `text`, with y measured up from the baseline.
func inkBounds(_ text: String, _ style: TextStyle) -> CGRect {
    let line = CTLineCreateWithAttributedString(NSAttributedString(string: text, attributes: [.font: style.uiFont]))
    return CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
}
