import SwiftUI

// Red minus blue isolates the heart, since the cup is grayscale.
private func heartTint(_ color: Color) -> ColorMatrix {
    let original = Color(argb: 0xFFFF5A16).components
    let contrast = original.r - original.b
    let target = color.components
    let red = Float((target.r - original.r) / contrast)
    let green = Float((target.g - original.g) / contrast)
    let blue = Float((target.b - original.b) / contrast)
    // SwiftUI's rows are r1…r5, g1…g5, b1…b5: r3 is Android's m13 (red out from blue in), and so on.
    var matrix = ColorMatrix()
    matrix.r1 = 1 + red
    matrix.r3 = -red
    matrix.g1 = green
    matrix.g3 = -green
    matrix.b1 = blue
    matrix.b3 = 1 - blue
    return matrix
}

struct SupportButton: View {
    var title = "Support"
    var fillWidth = false
    var beforeOpening: () -> Void = {}
    @Environment(\.openURL) private var openURL
    @Environment(\.palette) private var palette

    var body: some View {
        Button {
            beforeOpening()
            if let url = URL(string: "https://ko-fi.com/wouterapts/?hidefeed=true&widget=true&embed=true") { openURL(url) }
        } label: {
            HStack(spacing: 6) {
                Canvas { context, size in
                    context.addFilter(.colorMatrix(heartTint(palette.primary)))
                    context.draw(Image("support_kofi"), in: CGRect(origin: .zero, size: size))
                }
                .aspectRatio(161.0 / 130.0, contentMode: .fit)
                .frame(width: 28, height: 22).accessibilityHidden(true)
                Text(title).textStyle(Typo.labelLarge).oneLineButtonText().foregroundStyle(palette.primary)
            }
            .padding(.horizontal, 14)
            .frame(maxWidth: fillWidth ? .infinity : nil, minHeight: 44)
            .overlay(Capsule().strokeBorder(palette.outlineVariant, lineWidth: 1))
            .contentShape(Capsule())
        }
        .buttonStyle(PressScaleStyle())
        .accessibilityLabel("Support Y1 Advanced on Ko-fi")
    }
}

struct SupportSheet: View {
    let dismiss: () -> Void
    @Environment(\.palette) private var palette
    @State private var height: CGFloat = 300

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Enjoying Y1 Advanced?").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                Text("If you’ve found the app useful, you can buy me a coffee to support its development.")
                    .textStyle(Typo.bodyLarge)
                Caption("This won't pop up again!")
                SupportButton(title: "Buy me a coffee", fillWidth: true, beforeOpening: dismiss)
                Button(action: dismiss) {
                    Text("No thanks").textStyle(Typo.labelLarge).oneLineButtonText().foregroundStyle(palette.onSurfaceVariant)
                        .frame(maxWidth: .infinity, minHeight: 48).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .foregroundStyle(palette.onSurface)
            .padding(.horizontal, 24)
            // Android's sheet keeps 48 dp above the content for its drag handle.
            .padding(.top, 48)
            .padding(.bottom, 16)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        }
        // Android's sheet opens fully expanded at the height of its content.
        .presentationDetents([.height(height)])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }
}
