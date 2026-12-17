import Foundation

func normalizeTag(_ raw: String) -> String {
    let collapsed = raw.trimmed.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
    let short = String(collapsed.prefix(24))
    guard let first = short.first else { return short }
    return first.uppercased() + short.dropFirst()
}

/// Case-insensitive, accent-sensitive order (Android's Collator at SECONDARY strength), then code-unit order.
func sortedTags<C: Collection<String>>(_ tags: C) -> [String] {
    tags.sorted { a, b in
        let order = a.compare(b, options: [.caseInsensitive], range: nil, locale: .current)
        if order != .orderedSame { return order == .orderedAscending }
        return Array(a.utf16).lexicographicallyPrecedes(Array(b.utf16))
    }
}

func cleanTags<C: Collection<String>>(_ tags: C) -> [String] {
    var seen = Set<String>()
    return sortedTags(tags.compactMap { raw -> String? in
        let clean = normalizeTag(raw)
        if clean.isEmpty || !seen.insert(clean.lowercased()).inserted { return nil }
        return clean
    })
}

func renamedTags(_ tags: [String], from: String, to: String) -> [String] {
    if !tags.contains(where: { $0.equalsIgnoringCase(from) }) { return tags }
    return cleanTags(tags.compactMap { $0.equalsIgnoringCase(from) ? (to.isEmpty ? nil : to) : $0 })
}

protocol TagLibrary {
    var tags: [String] { get }
    func uses(_ tag: String) -> Int
    func rename(_ from: String, _ to: String)
    func delete(_ tag: String)
}

struct FixedTagLibrary: TagLibrary {
    let tags: [String]
    init(_ tags: [String]) { self.tags = cleanTags(tags) }
    func uses(_ tag: String) -> Int { 0 }
    func rename(_ from: String, _ to: String) {}
    func delete(_ tag: String) {}
    static let none = FixedTagLibrary([])
}
