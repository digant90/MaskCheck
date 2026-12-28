import AVFoundation
import SwiftUI

struct ContentView: View {
    @StateObject private var camera = CameraSession()

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if camera.authorization == .authorized && camera.failureMessage == nil {
                CameraPreview(session: camera.session)
                    .ignoresSafeArea()
                FaceOverlay(results: camera.results, imageSize: camera.imageSize)
                    .ignoresSafeArea()
            }

            VStack {
                Spacer()
                statusBanner
                    .padding(.horizontal, 20)
                    .padding(.bottom, 28)
            }
        }
        .preferredColorScheme(.dark)
        .onAppear { camera.start() }
        .onDisappear { camera.stop() }
    }

    private var statusBanner: some View {
        VStack(spacing: 12) {
            Text(statusText)
                .font(.headline)
                .multilineTextAlignment(.center)
                .foregroundStyle(.white)

            if camera.authorization == .denied || camera.authorization == .restricted {
                Button("Open Settings") {
                    guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
                    UIApplication.shared.open(url)
                }
                .buttonStyle(.borderedProminent)
                .tint(.white)
                .foregroundStyle(.black)
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var statusText: String {
        if let failureMessage = camera.failureMessage {
            return failureMessage
        }
        switch camera.authorization {
        case .denied, .restricted:
            return "Camera access is off. Enable it in Settings to detect masks."
        case .notDetermined:
            return "Camera permission is needed to detect masks."
        case .authorized:
            break
        @unknown default:
            return "Camera permission is needed to detect masks."
        }
        guard camera.isRunning else { return "Starting camera…" }
        guard !camera.results.isEmpty else { return "No face detected" }

        let summary: String
        if camera.results.contains(where: { $0.decision == .noMask }) {
            summary = "Not wearing a mask"
        } else if camera.results.allSatisfy({ $0.decision == .mask }) {
            summary = "Wearing a mask"
        } else {
            summary = "Unsure"
        }
        if camera.results.count > 1 {
            return "\(camera.results.count) faces · \(summary)"
        }
        return summary
    }
}

private struct FaceOverlay: View {
    let results: [FaceMaskResult]
    let imageSize: CGSize

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .topLeading) {
                ForEach(results) { result in
                    let rect = MaskGeometry.previewRect(
                        visionBox: result.boundingBox,
                        imageSize: imageSize,
                        viewSize: geo.size
                    )
                    ZStack(alignment: .topLeading) {
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(result.decision.color, lineWidth: 3)
                            .frame(width: rect.width, height: rect.height)
                            .offset(x: rect.minX, y: rect.minY)
                        Text(result.label)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.black)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(result.decision.color, in: Capsule())
                            .offset(x: rect.minX, y: max(8, rect.minY - 28))
                    }
                    .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)
                }
            }
        }
        .allowsHitTesting(false)
    }
}
