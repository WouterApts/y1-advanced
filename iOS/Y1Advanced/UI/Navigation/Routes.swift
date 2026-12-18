import Foundation

/// The screens. A `NavigationStack` path holds these, as Android's NavHost holds its serializable routes.
enum Route: Hashable, Codable {
    case drills(focusId: String? = nil, created: Bool = false)
    case trainings(arrivingId: String? = nil)
    case presetDetail(presetId: String)
    case settings
    case appearance
    case history
    case tags
    case about
    case licence(name: String)
    case calibration(instant: Bool = false)
    /// `presetId` opens a copy of that built-in drill, saved only when the user saves it.
    case editor(drillId: String, draft: Bool, dynamic: Bool, instant: Bool = false, presetId: String? = nil)
    case custom(drillId: String, presetId: String? = nil, instant: Bool = false)
    case playlist(trainingId: String, mode: PlaylistMode = .View)
    /// `turn` is 1 when Next drill opened the session and −1 for Previous, so it slides in from that side. `key` tells
    /// two sessions of the same drill apart, so each keeps its own clock.
    case session(SessionRoute)
    case summary(recordId: String, fresh: Bool)

    var editorId: String? {
        switch self {
        case let .editor(id, _, _, _, _), let .custom(id, _, _): id
        default: nil
        }
    }

    /// Screens that open without a slide, because they replace what was on screen in place.
    var instant: Bool {
        switch self {
        case let .editor(_, _, _, instant, _): instant
        case let .custom(_, _, instant): instant
        case let .calibration(instant): instant
        default: false
        }
    }

    /// Screens drawn on the plain background rather than the warm wash.
    var plainBackground: Bool {
        switch self {
        case .custom, .calibration, .summary, .presetDetail: true
        default: false
        }
    }

    /// Screens whose floating bottom action stays pinned behind the search keyboard rather than riding up with it.
    var ignoresKeyboard: Bool {
        switch self {
        case .drills, .trainings: true
        default: false
        }
    }

    /// Screens that must never pop natively without running their own exit sequence (e.g. stopping the Y1).
    var blocksNativePop: Bool {
        switch self {
        case .session: true
        default: false
        }
    }

    /// Screens where iOS 26+'s mid-screen right-swipe back is enabled outside interactive drag controls
    /// (`.blocksContentSwipeBack()`). Everything except live playback (`Session`), where leaving requires an
    /// intentional left-edge swipe or the top-left Back button.
    var allowsContentSwipe: Bool {
        !blocksNativePop
    }
}

struct SessionRoute: Hashable, Codable {
    var drillId: String?
    var presetId: String?
    var seed: Int
    var live: Bool
    var trainingId: String?
    var entryId: String?
    var turn = 0
    var key = newId()
}

enum PlaylistMode: String, Codable, Hashable { case View, New }

struct SessionRequest: Hashable, Codable, Identifiable {
    var drillId: String? = nil
    var presetId: String? = nil
    var seed: Int = Int.random(in: .min ... .max)
    var inlineDrill: Drill? = nil
    var trainingId: String? = nil
    var entryId: String? = nil

    /// For fullScreenCover(item:): a request is its own identity.
    var id: Self { self }
}

enum AppDialog: Hashable, Identifiable {
    case createDrill
    case support
    case confirmEnd
    case replaceOuting(trainingId: String, index: Int)
    case warning(SessionRequest)
    case calibrate(machine: String)
    case confirmTestShot(Step)
    case confirmCalibrationShot(MachineVisit)
    case testShot(message: String)
    case machineMismatch(machine: String, model: MachineModel)
    case connect(promptMachine: String? = nil)
    case reconnect
    case connectToStart(SessionRequest)

    var id: Self { self }

    var isConnection: Bool {
        switch self {
        case .connect, .reconnect, .connectToStart: true
        default: false
        }
    }
}
