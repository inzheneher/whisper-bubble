import Foundation

public struct DictationRecord: Codable, Identifiable, Equatable, Sendable {
    public let id: String
    public let timestampMs: Int64
    public let rawText: String
    public let finalText: String
    public let sttEngine: String
    public let postProcessLevel: String
    public let durationMs: Int64
    public let sttMs: Int64

    public init(
        id: String = UUID().uuidString,
        timestampMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        rawText: String,
        finalText: String,
        sttEngine: String,
        postProcessLevel: String,
        durationMs: Int64,
        sttMs: Int64
    ) {
        self.id = id
        self.timestampMs = timestampMs
        self.rawText = rawText
        self.finalText = finalText
        self.sttEngine = sttEngine
        self.postProcessLevel = postProcessLevel
        self.durationMs = durationMs
        self.sttMs = sttMs
    }
}

@MainActor
public final class HistoryStore: ObservableObject {
    @Published public private(set) var records: [DictationRecord] = []
    private let fileURL: URL
    private let maxItems = 100

    public init() {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        let dir = appSupport.appendingPathComponent("WhisperBubble", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        self.fileURL = dir.appendingPathComponent("history.json")
        if let data = try? Data(contentsOf: fileURL),
           let decoded = try? JSONDecoder().decode([DictationRecord].self, from: data) {
            self.records = decoded
        }
    }

    public func add(_ record: DictationRecord) {
        records = Array(([record] + records).prefix(maxItems))
        save()
    }

    public func clear() {
        records = []
        try? FileManager.default.removeItem(at: fileURL)
    }

    private func save() {
        guard let data = try? JSONEncoder().encode(records) else { return }
        try? data.write(to: fileURL, options: .atomic)
    }
}
