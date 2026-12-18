import SwiftUI
import UIKit

/// Route-scoped registry of back handlers — the iOS counterpart of Android's `BackHandler`.
///
/// One rule governs every screen: the left-edge swipe performs the same action as the top-left Back button.
/// When the top route has no enabled handler and permits native pop, UIKit's interactive pop runs normally.
/// When the top route has an enabled handler (open overlay, expanded panel, mode exit, unsaved changes, or active
/// session), native pop is refused and the scoped left-edge swipe invokes the handler past a cancelable threshold.
@MainActor
final class BackHandlers {
    private var handlers: [Route: () -> Void] = [:]
    private(set) var topRoute: Route?
    private lazy var coordinator = NavigationBackCoordinator(handlers: self)

    func sync(path: [Route]) {
        topRoute = path.last
        let active = Set(path)
        handlers = handlers.filter { active.contains($0.key) }
        coordinator.refresh()
    }

    func attach(to nav: UINavigationController) {
        coordinator.install(on: nav)
    }

    func set(_ route: Route, handler: (() -> Void)?) {
        handlers[route] = handler
        coordinator.refresh()
    }

    var currentHandler: (() -> Void)? {
        topRoute.flatMap { handlers[$0] }
    }

    var allowsNativePop: Bool {
        guard let topRoute else { return false }
        return !topRoute.blocksNativePop && handlers[topRoute] == nil
    }

    var allowsContentPop: Bool {
        guard let topRoute else { return false }
        return topRoute.allowsContentSwipe && !topRoute.blocksNativePop && handlers[topRoute] == nil
    }

    func triggerCurrent() {
        currentHandler?()
    }
}

private struct BackHandlersKey: EnvironmentKey {
    static let defaultValue: BackHandlers? = nil
}

private struct CurrentRouteKey: EnvironmentKey {
    static let defaultValue: Route? = nil
}

extension EnvironmentValues {
    var backHandlers: BackHandlers? {
        get { self[BackHandlersKey.self] }
        set { self[BackHandlersKey.self] = newValue }
    }

    var currentRoute: Route? {
        get { self[CurrentRouteKey.self] }
        set { self[CurrentRouteKey.self] = newValue }
    }
}

@MainActor
private final class BackHandlerBox {
    var perform: () -> Void = {}
}

private struct BackHandlerModifier: ViewModifier {
    let enabled: Bool
    let action: () -> Void
    @Environment(\.backHandlers) private var backHandlers
    @Environment(\.currentRoute) private var route
    @State private var box = BackHandlerBox()

    func body(content: Content) -> some View {
        // Keep the latest closure captures without triggering view invalidation.
        box.perform = action
        return content
            .onAppear { sync(enabled) }
            .onChange(of: enabled) { _, now in sync(now) }
            .accessibilityAction(.escape) {
                if enabled { box.perform() }
            }
    }

    private func sync(_ active: Bool) {
        guard let backHandlers, let route else { return }
        if active {
            let holder = box
            backHandlers.set(route, handler: { holder.perform() })
        } else {
            backHandlers.set(route, handler: nil)
        }
    }
}

extension View {
    /// Intercepts the screen's left-edge swipe back and VoiceOver two-finger escape while `enabled` is true.
    /// Does not clear on disappear, so covering this route with another pushed route (e.g. a session) keeps the
    /// handler intact until the route actually leaves the stack.
    func backHandler(enabled: Bool = true, perform action: @escaping () -> Void) -> some View {
        modifier(BackHandlerModifier(enabled: enabled, action: action))
    }
}

/// A left-edge pan recogniser that fails immediately on `touchesBegan` for touches outside the left edge zone
/// (`edgeWidth`), so it adds zero latency to sliders, 3D courts, or scrolling anywhere else on screen.
private final class LeftEdgePanGestureRecognizer: UIPanGestureRecognizer {
    var edgeWidth: CGFloat = 28

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesBegan(touches, with: event)
        guard let view, let touch = touches.first, touch.location(in: view).x <= edgeWidth else {
            state = .failed
            return
        }
    }
}

/// Separate delegate for `LeftEdgePanGestureRecognizer` so `NavigationBackCoordinator` only implements
/// `gestureRecognizerShouldBegin` for UIKit's `interactivePopGestureRecognizer` and
/// `interactiveContentPopGestureRecognizer`, preserving UIKit's native scroll-view failure coordination.
@MainActor
private final class EdgeInterceptorDelegate: NSObject, UIGestureRecognizerDelegate {
    private unowned let handlers: BackHandlers
    weak var navigationController: UINavigationController?

    init(handlers: BackHandlers) {
        self.handlers = handlers
    }

    func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        guard let nav = navigationController, nav.viewControllers.count > 1, nav.transitionCoordinator == nil,
              handlers.currentHandler != nil else { return false }
        if let pan = gestureRecognizer as? UIPanGestureRecognizer {
            let v = pan.velocity(in: pan.view)
            return v.x > 0 && v.x >= abs(v.y) * 1.2
        }
        return true
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                           shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
        // When an intercepted left-edge back swipe is armed, let it beat scroll/pan gestures at the screen edge.
        // Touches starting past `edgeWidth` already failed in `touchesBegan`, so non-edge pans are unaffected.
        handlers.currentHandler != nil && other is UIPanGestureRecognizer
    }
}

/// Scoped UIKit coordinator attached to the app's own `UINavigationController` (never touching unrelated navigation
/// controllers such as system photo pickers or share sheets).
@MainActor
private final class NavigationBackCoordinator: NSObject, UIGestureRecognizerDelegate {
    private unowned let handlers: BackHandlers
    private let interceptorDelegate: EdgeInterceptorDelegate
    private weak var navigationController: UINavigationController?
    private weak var edgePop: UIGestureRecognizer?
    private weak var contentPop: UIGestureRecognizer?
    private var edgeInterceptor: LeftEdgePanGestureRecognizer?

    init(handlers: BackHandlers) {
        self.handlers = handlers
        self.interceptorDelegate = EdgeInterceptorDelegate(handlers: handlers)
    }

    func install(on nav: UINavigationController) {
        if navigationController !== nav {
            if let oldNav = navigationController, let oldEdge = edgeInterceptor {
                oldNav.view.removeGestureRecognizer(oldEdge)
            }
            navigationController = nav
            interceptorDelegate.navigationController = nav
            let interceptor = LeftEdgePanGestureRecognizer(target: self, action: #selector(handleInterceptedEdge(_:)))
            interceptor.maximumNumberOfTouches = 1
            interceptor.cancelsTouchesInView = true
            interceptor.delegate = interceptorDelegate
            nav.view.addGestureRecognizer(interceptor)
            edgeInterceptor = interceptor
        }
        refresh()
    }

    func refresh() {
        guard let nav = navigationController else { return }
        if let pop = nav.interactivePopGestureRecognizer {
            if pop.delegate !== self { pop.delegate = self }
            if !pop.isEnabled { pop.isEnabled = true }
            edgePop = pop
        }
        if #available(iOS 26.0, *), let content = nav.interactiveContentPopGestureRecognizer {
            if content.delegate !== self { content.delegate = self }
            if !content.isEnabled { content.isEnabled = true }
            contentPop = content
        }
        let armed = handlers.currentHandler != nil
        if let edgeInterceptor, edgeInterceptor.isEnabled != armed {
            edgeInterceptor.isEnabled = armed
        }
    }

    @objc private func handleInterceptedEdge(_ pan: LeftEdgePanGestureRecognizer) {
        guard pan.state == .ended else { return }
        let dx = pan.translation(in: pan.view).x
        let vx = pan.velocity(in: pan.view).x
        // Trigger past threshold or on a brisk flick so the user can still slide back left to cancel.
        guard dx >= 60 || (dx > 16 && vx >= 500) else { return }
        tickHaptic()
        handlers.triggerCurrent()
    }

    func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        guard let nav = navigationController, nav.viewControllers.count > 1, nav.transitionCoordinator == nil else {
            return false
        }
        if gestureRecognizer === edgePop {
            return handlers.allowsNativePop
        }
        if gestureRecognizer === contentPop {
            return handlers.allowsContentPop
        }
        return true
    }
}

/// Lightweight UIView anchor placed in `ScreenChrome` so whichever screen is currently visible in the app's
/// `NavigationStack` locates the enclosing `UINavigationController` and attaches `BackHandlers` to it.
struct NavigationBackAnchor: UIViewRepresentable {
    let handlers: BackHandlers?

    func makeUIView(context: Context) -> AnchorView {
        let view = AnchorView()
        view.backgroundColor = .clear
        view.isUserInteractionEnabled = false
        view.handlers = handlers
        return view
    }

    func updateUIView(_ uiView: AnchorView, context: Context) {
        uiView.handlers = handlers
        uiView.attachIfReady()
    }

    final class AnchorView: UIView {
        var handlers: BackHandlers?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            attachIfReady()
        }

        func attachIfReady() {
            guard window != nil, let handlers, let nav = findNavigationController() else { return }
            handlers.attach(to: nav)
        }

        private func findNavigationController() -> UINavigationController? {
            var responder: UIResponder? = self
            while let current = responder {
                if let nav = current as? UINavigationController { return nav }
                if let vc = current as? UIViewController, let nav = vc.navigationController { return nav }
                responder = current.next
            }
            return nil
        }
    }
}
