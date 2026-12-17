import Foundation

extension Comparable {
    /// Kotlin's `coerceIn`.
    @inlinable func clamped(_ low: Self, _ high: Self) -> Self { min(max(self, low), high) }
    @inlinable func clamped(to range: ClosedRange<Self>) -> Self { clamped(range.lowerBound, range.upperBound) }
    @inlinable func atLeast(_ low: Self) -> Self { max(self, low) }
    @inlinable func atMost(_ high: Self) -> Self { min(self, high) }
}

/// A new random id, spelled like Java's `UUID.toString()` (lower case), so ids look the same in backups from both apps.
public func newId() -> String { UUID().uuidString.lowercased() }

/// Wall-clock time in epoch milliseconds, as Android's `System.currentTimeMillis()`.
public func epochMillis() -> Int { Int((Date().timeIntervalSince1970 * 1000).rounded(.down)) }

/// A clock that never jumps and keeps counting while the phone sleeps, as Android's `SystemClock.elapsedRealtime()`.
public func monotonicMillis() -> Int {
    var spec = timespec()
    clock_gettime(CLOCK_MONOTONIC, &spec)
    return Int(spec.tv_sec) * 1000 + Int(spec.tv_nsec) / 1_000_000
}

extension String {
    /// Kotlin's `ifBlank`.
    func ifBlank(_ fallback: @autoclosure () -> String) -> String {
        trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? fallback() : self
    }

    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }

    func equalsIgnoringCase(_ other: String) -> Bool { lowercased() == other.lowercased() }
}

extension Array {
    /// Kotlin's `getOrNull`.
    func at(_ index: Int) -> Element? { indices.contains(index) ? self[index] : nil }

    /// Kotlin's `distinctBy`: keeps the first element for each key.
    func distinct<K: Hashable>(by key: (Element) -> K) -> [Element] {
        var seen = Set<K>()
        return filter { seen.insert(key($0)).inserted }
    }

    /// Kotlin's `MutableList.add(to, removeAt(from))`.
    func moving(from: Int, to: Int) -> [Element] {
        var list = self
        list.insert(list.remove(at: from), at: to)
        return list
    }
}

extension Array where Element: Hashable {
    func distinct() -> [Element] { distinct(by: { $0 }) }
}

extension KeyedDecodingContainer {
    /// Reads an optional field, or [fallback] when it is missing or null, as kotlinx.serialization does for defaults.
    func value<T: Decodable>(_ key: Key, or fallback: @autoclosure () -> T) throws -> T {
        try decodeIfPresent(T.self, forKey: key) ?? fallback()
    }
}

/// Kotlin's `Float.toString()` for the values the app shows (one decimal or none): `2.5` and `10.0`.
func kotlinFloatText(_ value: Float) -> String {
    if value == value.rounded() { return String(format: "%.1f", Double(value)) }
    return "\(value)"
}

/// Kotlin's data-class `copy`: `step.with { $0.count = 3 }`.
protocol Copyable {}
extension Copyable {
    func with(_ change: (inout Self) -> Void) -> Self {
        var copy = self
        change(&copy)
        return copy
    }
}
