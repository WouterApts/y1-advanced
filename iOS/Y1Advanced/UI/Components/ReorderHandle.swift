import SwiftUI
import UIKit

/// Start a List move directly from its handle. The list still manages the gap, edge scrolling and drop.
struct ReorderHandle: UIGestureRecognizerRepresentable {
    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        return pan
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let coordinator = context.coordinator
        switch pan.state {
        case .began:
            var ancestor = pan.view
            while let view = ancestor, !(view is UICollectionView) { ancestor = view.superview }
            guard let list = ancestor as? UICollectionView, !list.hasActiveDrag else { return }
            // Use the touch-down point even when a quick drag has already crossed into the next row.
            let point = pan.location(in: list)
            let delta = pan.translation(in: list)
            let origin = CGPoint(x: point.x - delta.x, y: point.y - delta.y)
            guard let index = list.indexPathForItem(at: origin),
                  list.numberOfItems(inSection: index.section) > 1,
                  let frame = list.layoutAttributesForItem(at: index)?.frame,
                  list.beginInteractiveMovementForItem(at: index) else { return }
            // Keep the handle under the finger even on tall training cards with a bag marker.
            coordinator.list = list
            coordinator.centreX = frame.midX
            coordinator.offset = frame.midY - origin.y
            tickHaptic()
            fallthrough
        case .changed:
            guard let list = coordinator.list else { return }
            let target = CGPoint(x: coordinator.centreX, y: pan.location(in: list).y + coordinator.offset)
            list.updateInteractiveMovementTargetPosition(target)
        case .ended:
            coordinator.list?.endInteractiveMovement()
            coordinator.list = nil
        case .cancelled, .failed:
            coordinator.list?.cancelInteractiveMovement()
            coordinator.list = nil
        default: break
        }
    }

    static func dismantleUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, coordinator: Coordinator) {
        coordinator.list?.cancelInteractiveMovement()
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        weak var list: UICollectionView?
        var centreX: CGFloat = 0
        var offset: CGFloat = 0

        func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            guard let pan = gestureRecognizer as? UIPanGestureRecognizer else { return false }
            let v = pan.velocity(in: pan.view)
            return abs(v.y) > abs(v.x)
        }
    }
}
