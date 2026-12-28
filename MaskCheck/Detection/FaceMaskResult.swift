import CoreGraphics
import SwiftUI

enum MaskDecision: Equatable {
    case mask
    case noMask
    case unsure

    var title: String {
        switch self {
        case .mask: "Mask"
        case .noMask: "No mask"
        case .unsure: "Unsure"
        }
    }

    var color: Color {
        switch self {
        case .mask: .green
        case .noMask: .red
        case .unsure: Color(white: 0.75)
        }
    }
}

struct FaceMaskResult: Identifiable, Equatable {
    /// Stable within a single frame so SwiftUI can match boxes.
    let id: Int
    /// Vision normalized rect. Origin is the lower-left of the upright camera buffer.
    let boundingBox: CGRect
    let decision: MaskDecision
    let confidence: Float

    var label: String {
        "\(decision.title) \(Int((confidence * 100).rounded()))%"
    }
}

enum MaskGeometry {
    /// Expands a normalized Vision box so the crop includes cheeks and chin.
    static func paddedFaceBox(_ box: CGRect, factor: CGFloat = 0.25) -> CGRect {
        let padX = box.width * factor
        let padY = box.height * factor
        let expanded = CGRect(
            x: box.minX - padX,
            y: box.minY - padY,
            width: box.width + padX * 2,
            height: box.height + padY * 2
        )
        return expanded.intersection(CGRect(x: 0, y: 0, width: 1, height: 1))
    }

    /// Maps a Vision box into a resizeAspectFill preview.
    /// The front-camera preview is mirrored; the inference buffer is not, so X is mirrored here.
    static func previewRect(
        visionBox: CGRect,
        imageSize: CGSize,
        viewSize: CGSize,
        mirrorX: Bool = true
    ) -> CGRect {
        guard imageSize.width > 0, imageSize.height > 0, viewSize.width > 0, viewSize.height > 0 else {
            return .zero
        }

        var normalized = CGRect(
            x: visionBox.minX,
            y: 1 - visionBox.maxY,
            width: visionBox.width,
            height: visionBox.height
        )
        if mirrorX {
            normalized.origin.x = 1 - normalized.maxX
        }

        let scale = max(viewSize.width / imageSize.width, viewSize.height / imageSize.height)
        let scaledWidth = imageSize.width * scale
        let scaledHeight = imageSize.height * scale
        let xOffset = (viewSize.width - scaledWidth) / 2
        let yOffset = (viewSize.height - scaledHeight) / 2

        return CGRect(
            x: normalized.minX * scaledWidth + xOffset,
            y: normalized.minY * scaledHeight + yOffset,
            width: normalized.width * scaledWidth,
            height: normalized.height * scaledHeight
        )
    }
}
