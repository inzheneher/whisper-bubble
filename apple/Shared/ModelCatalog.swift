import Foundation

public struct ModelCatalogFile: Codable, Sendable {
    public let version: Int
    public let models: [WhisperModelInfo]
}

public struct WhisperModelInfo: Codable, Identifiable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let filename: String
    public let url: String
    public let sizeBytes: Int64
    public let recommended: Bool
    public let description: String

    public var sizeMb: Int { Int(sizeBytes / (1024 * 1024)) }
}

public final class ModelCatalog: @unchecked Sendable {
    public let models: [WhisperModelInfo]
    public let modelsDirectory: URL

    /// Loads the bundled models.json; falls back to ../shared/models.json for `swift run` from apple/.
    public convenience init(resourceBundle: Bundle = .main) {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        let dir = appSupport.appendingPathComponent("WhisperBubble/models", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)

        let candidateURLs: [URL?] = [
            resourceBundle.url(forResource: "models", withExtension: "json"),
            URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
                .appendingPathComponent("../shared/models.json")
        ]
        self.init(candidateURLs: candidateURLs.compactMap { $0 }, modelsDirectory: dir)
    }

    /// Uses the first URL that decodes; no models if none does.
    init(candidateURLs: [URL], modelsDirectory: URL) {
        self.modelsDirectory = modelsDirectory
        var loaded: [WhisperModelInfo] = []
        for url in candidateURLs {
            if let data = try? Data(contentsOf: url),
               let file = try? JSONDecoder().decode(ModelCatalogFile.self, from: data) {
                loaded = file.models
                break
            }
        }
        self.models = loaded
    }

    public func modelURL(for model: WhisperModelInfo) -> URL {
        modelsDirectory.appendingPathComponent(model.filename)
    }

    public func find(id: String) -> WhisperModelInfo? {
        models.first { $0.id == id }
    }

    public func isDownloaded(_ model: WhisperModelInfo) -> Bool {
        let url = modelURL(for: model)
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
              let size = attrs[.size] as? Int64 else { return false }
        return size > 1024 * 1024
    }
}
