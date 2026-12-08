import Foundation
import Testing
@testable import WhisperBubbleCore

@Suite struct SharedSpecsTests {
    let prompts: PromptCatalogFile
    let models: [WhisperModelInfo]

    init() throws {
        prompts = try JSONDecoder().decode(PromptCatalogFile.self, from: SharedSpecs.data("prompts.json"))
        models = try JSONDecoder().decode(ModelCatalogFile.self, from: SharedSpecs.data("models.json")).models
    }

    @Test func promptsDefineExactlyTheKnownLevels() {
        #expect(Set(prompts.levels.keys) == Set(PostProcessLevel.allCases.map(\.rawValue)))
    }

    @Test func activeLevelsHaveNonBlankSystemPrompt() {
        for level in PostProcessLevel.allCases where level != .off {
            let prompt = prompts.levels[level.rawValue]?.systemPrompt ?? ""
            #expect(!prompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, "blank prompt for \(level.rawValue)")
        }
    }

    @Test func activeLevelsHaveLabelAndDescription() {
        for level in PostProcessLevel.allCases where level != .off {
            let label = prompts.levels[level.rawValue]?.label ?? ""
            let description = prompts.levels[level.rawValue]?.shortDescription ?? ""
            #expect(!label.isEmpty, "blank label for \(level.rawValue)")
            #expect(!description.isEmpty, "blank shortDescription for \(level.rawValue)")
        }
    }

    @Test func offLevelHasBlankSystemPrompt() {
        #expect(prompts.levels["off"]?.systemPrompt.trimmingCharacters(in: .whitespacesAndNewlines) == "")
    }

    @Test func modelEntriesAreWellFormed() {
        for m in models {
            let url = URL(string: m.url)
            #expect(url?.scheme == "https", "\(m.id): url must be https")
            #expect(url?.lastPathComponent == m.filename, "\(m.id): url must end with filename")
            #expect(m.filename.hasSuffix(".bin"), "\(m.id): filename must end with .bin")
            // ModelCatalog.isDownloaded() treats files <= 1 MiB as incomplete.
            #expect(m.sizeBytes > 1024 * 1024, "\(m.id): sizeBytes must exceed 1 MiB")
            #expect(!m.name.isEmpty, "\(m.id): blank name")
        }
    }

    @Test func modelIdsAndFilenamesAreUnique() {
        #expect(!models.isEmpty)
        #expect(Set(models.map(\.id)).count == models.count)
        #expect(Set(models.map(\.filename)).count == models.count)
    }

    @Test func exactlyOneModelIsRecommended() {
        #expect(models.filter(\.recommended).count == 1)
    }

    @Test func defaultSelectedModelExistsInCatalog() {
        let defaultId = UserSettings().selectedModelId
        #expect(models.contains { $0.id == defaultId })
    }

    @Test func sizeMbRoundsDown() {
        let info = WhisperModelInfo(
            id: "x", name: "x", filename: "x.bin", url: "https://example.com/x.bin",
            sizeBytes: 3 * 1024 * 1024 + 5, recommended: false, description: ""
        )
        #expect(info.sizeMb == 3)
    }
}
