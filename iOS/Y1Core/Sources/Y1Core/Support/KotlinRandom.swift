/// Kotlin's `kotlin.random.Random(seed)` (XorWow), bit for bit.
///
/// Random drills, 2-Line Random and Oscillate patterns draw their visits from a seeded generator. Using the same
/// algorithm as the Android app means one seed gives the same packet on both platforms, so the Android tests'
/// expected packets also hold here.
public struct KotlinRandom: Sendable {
    private var x: Int32, y: Int32, z: Int32, w: Int32, v: Int32, addend: Int32

    public init(seed: Int64) {
        let seed1 = Int32(truncatingIfNeeded: seed)
        let seed2 = Int32(truncatingIfNeeded: seed >> 32)
        x = seed1
        y = seed2
        z = 0
        w = 0
        v = ~seed1
        addend = (seed1 << 10) ^ Int32(bitPattern: UInt32(bitPattern: seed2) >> 4)
        precondition((x | y | z | w | v) != 0, "Initial state must have at least one non-zero element.")
        for _ in 0..<64 { _ = nextInt() }
    }

    public init(seed: Int) { self.init(seed: Int64(seed)) }

    public mutating func nextInt() -> Int32 {
        var t = x
        t = t ^ Int32(bitPattern: UInt32(bitPattern: t) >> 2)
        x = y
        y = z
        z = w
        let v0 = v
        w = v0
        t = (t ^ (t << 1)) ^ v0 ^ (v0 << 4)
        v = t
        addend = addend &+ 362437
        return t &+ addend
    }

    private mutating func nextBits(_ bitCount: Int) -> Int32 {
        let value = nextInt()
        // Kotlin's takeUpperBits: ushr(32 - bitCount) and (-bitCount).shr(31)
        let shifted = Int32(bitPattern: UInt32(bitPattern: value) >> UInt32(32 - bitCount))
        let mask = Int32(-bitCount) >> 31
        return shifted & mask
    }

    private static func fastLog2(_ value: Int32) -> Int { 31 - value.leadingZeroBitCount }

    /// A value in `0 ..< until`.
    public mutating func nextInt(_ until: Int) -> Int { nextInt(from: 0, until: until) }

    public mutating func nextInt(from: Int, until: Int) -> Int {
        precondition(until > from, "Random range is empty: [\(from), \(until)).")
        let n = Int32(truncatingIfNeeded: until - from)
        if n > 0 || n == Int32.min {
            let rnd: Int32
            if n & (0 &- n) == n {
                rnd = nextBits(Self.fastLog2(n))
            } else {
                var value: Int32
                var bits: Int32
                repeat {
                    bits = Int32(bitPattern: UInt32(bitPattern: nextInt()) >> 1)
                    value = bits % n
                } while bits &- value &+ (n &- 1) < 0
                rnd = value
            }
            return from + Int(rnd)
        }
        while true {
            let rnd = Int(nextInt())
            if rnd >= from && rnd < until { return rnd }
        }
    }

    public mutating func nextLong() -> Int64 {
        let high = Int64(nextInt()) << 32
        return high &+ Int64(nextInt())
    }

    public mutating func nextLong(from: Int64, until: Int64) -> Int64 {
        precondition(until > from, "Random range is empty: [\(from), \(until)).")
        let n = until &- from
        if n > 0 {
            let rnd: Int64
            if n & -n == n {
                let nLow = Int32(truncatingIfNeeded: n)
                let nHigh = Int32(truncatingIfNeeded: Int64(bitPattern: UInt64(bitPattern: n) >> 32))
                if nLow != 0 {
                    rnd = Int64(nextBits(Self.fastLog2(nLow))) & 0xFFFF_FFFF
                } else if nHigh == 1 {
                    rnd = Int64(nextInt()) & 0xFFFF_FFFF
                } else {
                    rnd = (Int64(nextBits(Self.fastLog2(nHigh))) << 32) &+ (Int64(nextInt()) & 0xFFFF_FFFF)
                }
            } else {
                var value: Int64
                var bits: Int64
                repeat {
                    bits = Int64(bitPattern: UInt64(bitPattern: nextLong()) >> 1)
                    value = bits % n
                } while bits &- value &+ (n &- 1) < 0
                rnd = value
            }
            return from &+ rnd
        }
        while true {
            let rnd = nextLong()
            if rnd >= from && rnd < until { return rnd }
        }
    }

    public mutating func nextLong(from: Int, until: Int) -> Int {
        Int(nextLong(from: Int64(from), until: Int64(until)))
    }

    public mutating func nextDouble() -> Double {
        // Kotlin's doubleFromParts(nextBits(26), nextBits(27))
        let hi26 = Int64(nextBits(26))
        let low27 = Int64(nextBits(27))
        return Double((hi26 << 27) + low27) / Double(Int64(1) << 53)
    }

    /// Kotlin's `Collection.random(random)`.
    public mutating func element<T>(of list: [T]) -> T {
        precondition(!list.isEmpty, "Collection is empty.")
        return list[nextInt(list.count)]
    }
}
