import AVFoundation
import Combine
import CoreVideo

final class CameraSession: NSObject, ObservableObject {
    let session = AVCaptureSession()

    @Published private(set) var authorization: AVAuthorizationStatus = AVCaptureDevice.authorizationStatus(for: .video)
    @Published private(set) var isRunning = false
    @Published private(set) var results: [FaceMaskResult] = []
    @Published private(set) var imageSize: CGSize = .zero
    @Published private(set) var failureMessage: String?

    private let sessionQueue = DispatchQueue(label: "maskcheck.session")
    private let captureQueue = DispatchQueue(label: "maskcheck.capture")
    private let detectorLock = NSLock()
    private var detector: MaskDetector?
    private var detectorLoadFailed = false
    private var isConfigured = false

    func start() {
        let status = AVCaptureDevice.authorizationStatus(for: .video)
        DispatchQueue.main.async {
            self.authorization = status
        }
        switch status {
        case .authorized:
            configureAndStart()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                DispatchQueue.main.async {
                    self?.authorization = granted ? .authorized : .denied
                }
                if granted {
                    self?.configureAndStart()
                }
            }
        case .denied, .restricted:
            break
        @unknown default:
            break
        }
    }

    func stop() {
        sessionQueue.async { [weak self] in
            guard let self, self.session.isRunning else { return }
            self.session.stopRunning()
            DispatchQueue.main.async {
                self.isRunning = false
            }
        }
    }

    private func configureAndStart() {
        sessionQueue.async { [weak self] in
            self?.configureIfNeeded()
            self?.startRunning()
        }
    }

    private func configureIfNeeded() {
        guard !isConfigured else { return }

        session.beginConfiguration()
        session.sessionPreset = .hd1280x720
        defer { session.commitConfiguration() }

        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front) else {
            publishFailure("This device has no front camera.")
            return
        }

        do {
            let input = try AVCaptureDeviceInput(device: device)
            guard session.canAddInput(input) else {
                publishFailure("The front camera could not be opened.")
                return
            }
            session.addInput(input)
        } catch {
            publishFailure("The front camera could not be opened.")
            return
        }

        let output = AVCaptureVideoDataOutput()
        output.alwaysDiscardsLateVideoFrames = true
        output.videoSettings = [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA
        ]
        output.setSampleBufferDelegate(self, queue: captureQueue)
        guard session.canAddOutput(output) else {
            publishFailure("The camera could not provide video frames.")
            return
        }
        session.addOutput(output)

        if let connection = output.connection(with: .video), connection.isVideoRotationAngleSupported(90) {
            connection.videoRotationAngle = 90
        }

        isConfigured = true
        DispatchQueue.main.async {
            self.failureMessage = nil
        }
    }

    private func startRunning() {
        guard isConfigured, !session.isRunning else { return }
        session.startRunning()
        DispatchQueue.main.async {
            self.isRunning = self.session.isRunning
        }
    }

    private func publishFailure(_ message: String) {
        DispatchQueue.main.async {
            self.failureMessage = message
            self.isRunning = false
        }
    }

    private func loadDetector() -> MaskDetector? {
        detectorLock.lock()
        defer { detectorLock.unlock() }
        if let detector {
            return detector
        }
        // A failed load is permanent for this session; don't retry it on every frame.
        if detectorLoadFailed {
            return nil
        }
        do {
            let created = try MaskDetector()
            detector = created
            DispatchQueue.main.async {
                if self.failureMessage != nil {
                    self.failureMessage = nil
                }
            }
            return created
        } catch {
            detectorLoadFailed = true
            publishFailure("The mask classifier could not be loaded.")
            return nil
        }
    }
}

extension CameraSession: AVCaptureVideoDataOutputSampleBufferDelegate {
    func captureOutput(
        _ output: AVCaptureOutput,
        didOutput sampleBuffer: CMSampleBuffer,
        from connection: AVCaptureConnection
    ) {
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        guard let detector = loadDetector() else { return }

        let detected: [FaceMaskResult]
        do {
            detected = try detector.detect(in: pixelBuffer)
        } catch {
            return
        }

        let size = CGSize(
            width: CVPixelBufferGetWidth(pixelBuffer),
            height: CVPixelBufferGetHeight(pixelBuffer)
        )
        DispatchQueue.main.async { [weak self] in
            self?.results = detected
            self?.imageSize = size
        }
    }
}
