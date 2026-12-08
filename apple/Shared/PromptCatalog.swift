import Foundation

public struct PromptCatalogFile: Codable, Sendable {
    public let version: Int
    public let levels: [String: PromptLevelSpec]
}

public struct PromptLevelSpec: Codable, Sendable {
    public let label: String
    public let shortDescription: String
    public let systemPrompt: String
}

public final class PromptCatalog: @unchecked Sendable {
    private let levels: [String: PromptLevelSpec]

    /// Loads the bundled prompts.json; falls back to ../shared/prompts.json for `swift run` from apple/.
    public convenience init(resourceBundle: Bundle = .main) {
        let candidateURLs: [URL?] = [
            resourceBundle.url(forResource: "prompts", withExtension: "json"),
            URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
                .appendingPathComponent("../shared/prompts.json")
        ]
        self.init(candidateURLs: candidateURLs.compactMap { $0 })
    }

    /// Uses the first URL that decodes; no levels if none does.
    init(candidateURLs: [URL]) {
        var loaded: [String: PromptLevelSpec] = [:]
        for url in candidateURLs {
            if let data = try? Data(contentsOf: url),
               let file = try? JSONDecoder().decode(PromptCatalogFile.self, from: data) {
                loaded = file.levels
                break
            }
        }
        self.levels = loaded
    }

    public func systemPrompt(for level: PostProcessLevel) -> String {
        levels[level.rawValue]?.systemPrompt ?? ""
    }
}
