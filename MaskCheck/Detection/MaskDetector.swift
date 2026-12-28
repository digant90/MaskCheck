import CoreML
import CoreVideo
import Vision

final class MaskDetector {
    static let confidenceThreshold: Float = 0.6

    private let classifyRequest: VNCoreMLRequest

    init() throws {
        let configuration = MLModelConfiguration()
        let model = try MaskClassifier(configuration: configuration).model
        let visionModel = try VNCoreMLModel(for: model)
        let request = VNCoreMLRequest(model: visionModel)
        // The checkpoint was trained by stretching each face crop to 224×224.
        request.imageCropAndScaleOption = .scaleFill
        classifyRequest = request
    }

    func detect(in pixelBuffer: CVPixelBuffer) throws -> [FaceMaskResult] {
        let orientation = Self.uprightOrientation(for: pixelBuffer)
        let handler = VNImageRequestHandler(cvPixelBuffer: pixelBuffer, orientation: orientation, options: [:])
        let faceRequest = VNDetectFaceRectanglesRequest()
        try handler.perform([faceRequest])

        let faces = faceRequest.results ?? []
        var results: [FaceMaskResult] = []
        results.reserveCapacity(faces.count)

        for (index, face) in faces.enumerated() {
            let region = MaskGeometry.paddedFaceBox(face.boundingBox)
            guard region.width > 0.02, region.height > 0.02 else { continue }

            classifyRequest.regionOfInterest = region
            try handler.perform([classifyRequest])
            guard let top = (classifyRequest.results as? [VNClassificationObservation])?.first else { continue }

            results.append(
                FaceMaskResult(
                    id: index,
                    boundingBox: face.boundingBox,
                    decision: Self.decision(for: top),
                    confidence: top.confidence
                )
            )
        }
        return results
    }

    private static func decision(for observation: VNClassificationObservation) -> MaskDecision {
        guard observation.confidence >= confidenceThreshold else { return .unsure }
        switch observation.identifier {
        case "mask":
            return .mask
        case "no_mask":
            return .noMask
        default:
            return .unsure
        }
    }

    /// Buffers that are still landscape are the unrotated camera sensor. Portrait holding maps those with `.right`.
    private static func uprightOrientation(for pixelBuffer: CVPixelBuffer) -> CGImagePropertyOrientation {
        let width = CVPixelBufferGetWidth(pixelBuffer)
        let height = CVPixelBufferGetHeight(pixelBuffer)
        return height >= width ? .up : .right
    }
}
