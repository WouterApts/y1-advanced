/// `aim` is for drawing the shot; the pan in `visit` is what the Y1 receives.
struct CalibrationStep: Hashable, Sendable {
    let label: String
    let visit: MachineVisit
    var aim: Float = 0
}

private func signed(_ v: Float) -> String {
    let whole = v.truncatingRemainder(dividingBy: 1) == 0 ? "\(abs(Int(v)))" : "\(abs(v))"
    return v < 0 ? "−\(whole)" : "+\(whole)"
}

private func calibrationShot(_ index: Int, _ speed: Int, _ angle: Int, spin: Int = 0, aim: Float = 0, model: MachineModel = .Y1) -> CalibrationStep {
    let wheels = model.tables.wheelPair(speed, spin)
    let label = ["Speed \(speed)", "\(angle)°", spin != 0 ? "Spin \(signed(Float(spin)))" : nil,
                 aim != 0 ? "Aim \(signed(aim))°" : nil].compactMap { $0 }.joined(separator: " · ")
    return CalibrationStep(label: label,
                           visit: MachineVisit(wheelA: wheels.a, wheelB: wheels.b, pan: try! ShotGeometry.pan(aim, model: model),
                                               elevation: model.tables.elevation(angle), count: 2, timing: 6, recovery: false,
                                               selectionIndex: index),
                           aim: aim)
}

/// The shots were chosen by simulating calibrations: machines drawn from the fit's priors, taps 0.4 m off, the app's
/// own fit, and the error of the fitted model over every shot a drill can play. Three things matter most:
/// - Low drives (25 to 35°) and high balls (50 to 60°). A launch angle error moves their bounces in opposite directions
///   while a speed error moves both the same way, so the fit can tell the two apart. The launch angle is the largest
///   source of error before calibration.
/// - Most distance shots are a left and right pair at ±10°, so the same balls also measure aim width and centre.
/// - Speeds spread over the range, so a speed error that differs between slow and fast wheels averages out. A spin
///   pair at the fastest wheels, where spin bends the ball most, measures spin.
/// Two plain straight balls, one short and one deep, cover the whole length of the court and do not depend on how the
/// model slows aimed balls. Against the earlier eight shots this lowers the average bounce error after calibration
/// from 0.37 to 0.31 m in tennis and from 0.35 to 0.30 m in padel. It also helps when the machine differs from the
/// model in ways the fit cannot express.
enum TrajectoryCalibration {
    static let title = "Trajectory calibration"
    /// The Y1 stands in the middle of the baseline, its back on the line. Each ball bounces 4.1 to 8.9 m past the
    /// net, the aimed ones 3.4 to 3.6 m from the centre line, inside the singles lines. The highest flies 6 m high.
    /// Each ball still clears the net and bounces inside the doubles court on a machine that is 6 % faster or slower,
    /// launches 2° higher or lower, aims 10 % wider or narrower and 2° off centre, and has up to twice the spin
    /// (ShotGeometryTests checks this). The short ball then stays in the service box.
    static let steps: [CalibrationStep] = [
        // Straight and plain: a short ball into the service box, and a full-power one.
        calibrationShot(0, 7, 35),
        calibrationShot(1, 12, 30),
        // Low drives and high balls, each a left and right pair.
        calibrationShot(2, 11, 30, aim: -10),
        calibrationShot(3, 11, 30, aim: 10),
        calibrationShot(4, 10, 30, aim: -10),
        calibrationShot(5, 10, 30, aim: 10),
        calibrationShot(6, 8, 60, aim: -10),
        calibrationShot(7, 8, 60, aim: 10),
        // Both have the same mean wheel, so only spin tells them apart.
        calibrationShot(8, 12, 30, spin: 2),
        calibrationShot(9, 12, 30, spin: -2),
    ]

    /// The Y1 stands in the middle of the back glass, its back against it. The court is 1.9 m shorter than in tennis,
    /// so the shots fly slower. Each ball bounces 3.1 to 7.6 m past the net, the aimed ones 2.7 to 3 m from the centre
    /// line. The highest flies 4.8 m high. Each ball still clears the net and bounces in the court before it reaches
    /// any glass on a machine that is 6 % faster or slower, launches 2° higher or lower, aims 10 % wider or narrower
    /// and 2° off centre, and has up to twice the spin (ShotGeometryTests checks this). The short ball then stays in
    /// the service zone, and the deep one bounces at least 35 cm short of the glass.
    static let padelSteps: [CalibrationStep] = [
        // Straight and plain: a short ball into the service zone, and a deep one.
        calibrationShot(0, 5, 50),
        calibrationShot(1, 8, 35),
        // Low drives and high balls, each a left and right pair.
        calibrationShot(2, 9, 25, aim: -10),
        calibrationShot(3, 9, 25, aim: 10),
        calibrationShot(4, 8, 30, aim: -10),
        calibrationShot(5, 8, 30, aim: 10),
        calibrationShot(6, 6, 60, aim: -10),
        calibrationShot(7, 6, 60, aim: 10),
        // Both have the same mean wheel, so only spin tells them apart.
        calibrationShot(8, 10, 30, spin: 2),
        calibrationShot(9, 10, 30, spin: -2),
    ]

    static let pickleballSteps = [
        calibrationShot(0, 6, 30, model: .Y1PB),
        calibrationShot(1, 9, 20, model: .Y1PB),
        calibrationShot(2, 8, 25, aim: -7.5, model: .Y1PB),
        calibrationShot(3, 8, 25, aim: 7.5, model: .Y1PB),
        calibrationShot(4, 7, 30, aim: -7.5, model: .Y1PB),
        calibrationShot(5, 7, 30, aim: 7.5, model: .Y1PB),
        calibrationShot(6, 6, 60, aim: -7.5, model: .Y1PB),
        calibrationShot(7, 6, 60, aim: 7.5, model: .Y1PB),
        calibrationShot(8, 9, 35, spin: 2, model: .Y1PB),
        calibrationShot(9, 9, 35, spin: -2, model: .Y1PB),
    ]

    static func steps(_ sport: Sport) -> [CalibrationStep] {
        switch sport {
        case .Tennis: steps
        case .Padel: padelSteps
        case .Pickleball: pickleballSteps
        }
    }
}
