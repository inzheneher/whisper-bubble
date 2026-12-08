import Foundation

public struct DownloadProgress: Equatable, Sendable {
    public let modelId: String
    public let downloadedBytes: Int64
    public let totalBytes: Int64
    public let error: String?

    public var fraction: Double {
        guard totalBytes > 0 else { return 0 }
        return min(1.0, max(0.0, Double(downloadedBytes) / Double(totalBytes)))
    }
}

private final class DownloadDelegateBridge: NSObject, URLSessionDownloadDelegate, @unchecked Sendable {
    var onProgress: ((Int64, Int64) -> Void)?
    var onFinish: ((URL) -> Void)?
    var onError: ((Error) -> Void)?

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didWriteData bytesWritten: Int64,
        totalBytesWritten: Int64,
        totalBytesExpectedToWrite: Int64
    ) {
        onProgress?(totalBytesWritten, totalBytesExpectedToWrite)
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didFinishDownloadingTo location: URL
    ) {
        onFinish?(location)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let error {
            onError?(error)
        }
    }
}

@MainActor
public final class ModelDownloader: ObservableObject {
    @Published public var activeDownload: DownloadProgress?
    @Published public var catalogVersion: Int = 0

    private let catalog: ModelCatalog
    private var session: URLSession?
    private var activeTask: URLSessionDownloadTask?
    private var delegateBridge: DownloadDelegateBridge?
    private var onCompletedCallback: (@MainActor () -> Void)?
    private var activeModel: WhisperModelInfo?

    public init(catalog: ModelCatalog) {
        self.catalog = catalog
    }

    public func startDownload(model: WhisperModelInfo, onCompleted: (@MainActor () -> Void)? = nil) {
        if activeTask != nil && activeDownload?.error == nil { return }
        guard let remoteURL = URL(string: model.url) else { return }

        activeModel = model
        onCompletedCallback = onCompleted
        activeDownload = DownloadProgress(modelId: model.id, downloadedBytes: 0, totalBytes: model.sizeBytes, error: nil)

        let bridge = DownloadDelegateBridge()
        let targetURL = catalog.modelURL(for: model)
        let modelId = model.id
        let fallbackTotal = model.sizeBytes

        var lastUpdate = Date.distantPast
        bridge.onProgress = { [weak self] written, expected in
            let now = Date()
            guard now.timeIntervalSince(lastUpdate) >= 0.1 else { return }
            lastUpdate = now
            let total = expected > 0 ? expected : fallbackTotal
            Task { @MainActor in
                self?.activeDownload = DownloadProgress(
                    modelId: modelId,
                    downloadedBytes: written,
                    totalBytes: total,
                    error: nil
                )
            }
        }

        bridge.onFinish = { [weak self] tempLocation in
            do {
                if FileManager.default.fileExists(atPath: targetURL.path) {
                    try FileManager.default.removeItem(at: targetURL)
                }
                try FileManager.default.moveItem(at: tempLocation, to: targetURL)
                Task { @MainActor in
                    guard let self else { return }
                    self.activeDownload = nil
                    self.activeTask = nil
                    self.activeModel = nil
                    self.catalogVersion += 1
                    self.onCompletedCallback?()
                    self.onCompletedCallback = nil
                    self.session?.invalidateAndCancel()
                    self.session = nil
                }
            } catch {
                Task { @MainActor in
                    self?.activeDownload = DownloadProgress(
                        modelId: modelId,
                        downloadedBytes: 0,
                        totalBytes: fallbackTotal,
                        error: error.localizedDescription
                    )
                    self?.activeTask = nil
                }
            }
        }

        bridge.onError = { [weak self] error in
            let nsErr = error as NSError
            if nsErr.domain == NSURLErrorDomain && nsErr.code == NSURLErrorCancelled {
                Task { @MainActor in
                    self?.activeDownload = nil
                    self?.activeTask = nil
                }
                return
            }
            Task { @MainActor in
                self?.activeDownload = DownloadProgress(
                    modelId: modelId,
                    downloadedBytes: 0,
                    totalBytes: fallbackTotal,
                    error: error.localizedDescription
                )
                self?.activeTask = nil
            }
        }

        let config = URLSessionConfiguration.default
        config.waitsForConnectivity = true
        config.httpMaximumConnectionsPerHost = 6
        let urlSession = URLSession(configuration: config, delegate: bridge, delegateQueue: nil)
        let task = urlSession.downloadTask(with: remoteURL)

        self.delegateBridge = bridge
        self.session = urlSession
        self.activeTask = task
        task.resume()
    }

    public func cancelDownload() {
        activeTask?.cancel()
        activeTask = nil
        session?.invalidateAndCancel()
        session = nil
        activeModel = nil
        activeDownload = nil
    }

    public func delete(model: WhisperModelInfo) {
        try? FileManager.default.removeItem(at: catalog.modelURL(for: model))
        catalogVersion += 1
    }
}
