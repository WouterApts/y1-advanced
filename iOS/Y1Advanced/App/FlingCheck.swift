#if DEBUG
import SwiftUI

/// Opens another shot while the first one's slider still coasts.
struct FlingCheck: View {
    let owned: Bool
    @State private var fine = FineSteps.angle()
    @State private var shots: [Float] = [10, 30]
    @State private var open = 0

    init(owned: Bool, fine on: Bool) {
        self.owned = owned
        let steps = FineSteps.angle()
        steps.on = on
        _fine = State(initialValue: steps)
    }

    var body: some View {
        VStack(spacing: 40) {
            Text("A \(Int(shots[0])) B \(Int(shots[1])) open \(open)").accessibilityIdentifier("state")
            LevelSlider(label: "Angle", value: shots[open], values: ProgramLevels.angle.map { Float($0) }, unit: "°", fine: fine,
                        owner: owned ? AnyHashable(open) : nil, onSliding: { moving in
                guard moving, open == 0 else { return }
                Task { @MainActor in
                    try? await Task.sleep(for: .milliseconds(350))
                    open = 1
                }
            }) { shots[open] = $0 }
        }
        .padding(20)
    }
}
#endif
