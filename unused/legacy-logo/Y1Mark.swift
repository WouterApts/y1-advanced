// The old logo on Home and the welcome screen, from iOS/Y1Advanced/UI/Components/Icons.swift.

struct Y1Mark: View {
    var numeral: Color

    var body: some View {
        Canvas { context, size in
            let s = min(size.width / 88, size.height / 60)
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 88 * s) / 2, y: (size.height - 60 * s) / 2))
            var y = Path()
            y.addLines([CGPoint(x: 0.25, y: 0), CGPoint(x: 3.25, y: 0), CGPoint(x: 23.75, y: 15), CGPoint(x: 17.75, y: 30)])
            y.closeSubpath()
            y.addLines([CGPoint(x: 10.25, y: 60), CGPoint(x: 34.25, y: 0), CGPoint(x: 46.25, y: 0), CGPoint(x: 46.25, y: 60)])
            y.closeSubpath()
            var one = Path()
            one.addLines([CGPoint(x: 51.75, y: 0), CGPoint(x: 63.75, y: 0), CGPoint(x: 87.75, y: 60), CGPoint(x: 51.75, y: 60)])
            one.closeSubpath()
            context.fill(y.applying(fit), with: .color(AdvancedRed))
            context.fill(one.applying(fit), with: .color(numeral))
        }
        .aspectRatio(88 / 60, contentMode: .fit)
    }
}
