import Foundation
import Testing
@testable import WhisperBubbleCore

@Suite struct CatalogLoadingTests {
    private let missing = URL(fileURLWithPath: "/nonexistent/whisper-bubble/shared.json")

    @Test func promptCatalogUsesFirstDecodableURL() {
        let catalog = PromptCatalog(candidateURLs: [missing, SharedSpecs.url("prompts.json")])
        #expect(!catalog.systemPrompt(for: .medium).isEmpty)
        #expect(catalog.systemPrompt(for: .off).isEmpty)
    }

    @Test func promptCatalogWithoutSourcesIsEmpty() {
        let catalog = PromptCatalog(candidateURLs: [missing])
        #expect(catalog.systemPrompt(for: .medium) == "")
    }

    @Test func modelCatalogUsesFirstDecodableURL() {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("wb-tests-\(UUID().uuidString)")
        let catalog = ModelCatalog(candidateURLs: [missing, SharedSpecs.url("models.json")], modelsDirectory: dir)
        #expect(!catalog.models.isEmpty)
        let model = catalog.find(id: UserSettings().selectedModelId)
        #expect(model != nil)
        if let model {
            #expect(catalog.modelURL(for: model) == dir.appendingPathComponent(model.filename))
            #expect(!catalog.isDownloaded(model))
        }
    }

    @Test func modelCatalogWithoutSourcesIsEmpty() {
        let catalog = ModelCatalog(candidateURLs: [missing], modelsDirectory: FileManager.default.temporaryDirectory)
        #expect(catalog.models.isEmpty)
    }
}
