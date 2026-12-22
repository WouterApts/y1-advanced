enum DrillSort: String, CaseIterable, Sendable {
    case `Type` = "Type", New, NameAsc, NameDesc

    var label: String {
        switch self {
        case .Type: "Type"
        case .New: "New"
        case .NameAsc: "A–Z"
        case .NameDesc: "Z–A"
        }
    }
}

struct BagFilterOption: Hashable, Sendable {
    let key: String
    let label: String
    var builtIn: BagPosition? = nil
    var customBag: CustomBagPosition? = nil
}

extension Drill {
    var bagFilterKey: String { customBag.map { "custom:\($0.id)" } ?? "builtin:\(placement.name)" }
}

func allBagFilterOptions(_ drills: [Drill], _ customPositions: [CustomBagPosition], _ sport: Sport) -> [BagFilterOption] {
    let usedBuiltIns = Set(drills.filter { $0.customBag == nil }.map(\.placement))
    let orderedBuiltIns = (sport.bagPositions + BagPosition.allCases.filter { usedBuiltIns.contains($0) }).distinct()
        .map { BagFilterOption(key: "builtin:\($0.name)", label: $0.description, builtIn: $0) }
    var customById: [String: CustomBagPosition] = [:]
    var order: [String] = []
    for bag in customPositions + drills.compactMap(\.customBag) where customById[bag.id] == nil {
        customById[bag.id] = bag
        order.append(bag.id)
    }
    let orderedCustom = order.map { customById[$0]! }
        .enumerated().sorted { ($0.element.name.trimmed.lowercased(), $0.offset) < ($1.element.name.trimmed.lowercased(), $1.offset) }
        .map { BagFilterOption(key: "custom:\($0.element.id)", label: $0.element.name, customBag: $0.element) }
    return orderedBuiltIns + orderedCustom
}

/// My Drills' filter, per sport. It lasts while the app runs and is never saved.
struct DrillFilter: Hashable, Sendable, Copyable {
    var type: DrillType? = nil
    var bagKey: String? = nil
    var tags: [String] = []

    /// This filter, loosened just enough to show `drill`.
    func showing(_ drill: Drill) -> DrillFilter {
        DrillFilter(type: type == drill.type ? type : nil,
                    bagKey: bagKey == drill.bagFilterKey ? bagKey : nil,
                    tags: tags.filter { tag in drill.tags.contains { $0.equalsIgnoringCase(tag) } })
    }
}

/// Stable sort, as Kotlin's sortedWith.
extension Array {
    func stableSorted(by less: (Element, Element) -> Bool) -> [Element] {
        enumerated().sorted { a, b in
            if less(a.element, b.element) { return true }
            if less(b.element, a.element) { return false }
            return a.offset < b.offset
        }.map(\.element)
    }
}

func filterAndSortDrills(_ drills: [Drill], _ sort: DrillSort, _ types: Set<DrillType>, _ tags: Set<String>,
                         _ bagKeys: Set<String> = []) -> [Drill] {
    let filtered = drills.filter { drill in
        (types.isEmpty || types.contains(drill.type)) &&
            (tags.isEmpty || tags.allSatisfy { tag in drill.tags.contains { $0.equalsIgnoringCase(tag) } }) &&
            (bagKeys.isEmpty || bagKeys.contains(drill.bagFilterKey))
    }
    // Each name is prepared once, not again for every comparison.
    func byKey(_ less: ((type: Int, name: String), (type: Int, name: String)) -> Bool) -> [Drill] {
        filtered.map { (drill: $0, key: (type: $0.type.ordinal, name: $0.name.trimmed.lowercased())) }
            .stableSorted { less($0.key, $1.key) }.map(\.drill)
    }
    switch sort {
    case .Type:
        return byKey { $0 < $1 }
    case .New:
        return filtered.enumerated().sorted { a, b in
            a.element.updatedAt != b.element.updatedAt ? a.element.updatedAt > b.element.updatedAt : a.offset > b.offset
        }.map(\.element)
    case .NameAsc:
        return byKey { $0.name < $1.name }
    case .NameDesc:
        return byKey { $0.name > $1.name }
    }
}

/// For each candidate tag, how many drills the filter would show with it chosen as well.
func tagMatchCounts(_ drills: [Drill], _ types: Set<DrillType>, _ chosen: Set<String>, _ bagKeys: Set<String>,
                    _ candidates: [String]) -> [String: Int] {
    let shown = filterAndSortDrills(drills, .Type, types, chosen, bagKeys)
    var counts: [String: Int] = [:]
    for tag in candidates {
        counts[tag] = chosen.contains { $0.equalsIgnoringCase(tag) } ? shown.count
            : shown.filter { drill in drill.tags.contains { $0.equalsIgnoringCase(tag) } }.count
    }
    return counts
}
