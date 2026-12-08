import Foundation
import Testing
@testable import WhisperBubbleCore

/// Intercepts URLSession.shared requests. Tests using it run serialized.
final class StubURLProtocol: URLProtocol, @unchecked Sendable {
    struct Stub { var status: Int; var body: String }
    nonisolated(unsafe) static var stub = Stub(status: 200, body: "{}")
    nonisolated(unsafe) static var lastRequestBody: Data?
    nonisolated(unsafe) static var requestCount = 0

    static func reset(status: Int = 200, body: String = "{}") {
        stub = Stub(status: status, body: body)
        lastRequestBody = nil
        requestCount = 0
    }

    override class func canInit(with request: URLRequest) -> Bool { request.url?.host == "stub.test" }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        Self.requestCount += 1
        Self.lastRequestBody = request.httpBody ?? request.httpBodyStream.map(Self.readAll)
        let resp = HTTPURLResponse(url: request.url!, statusCode: Self.stub.status, httpVersion: nil, headerFields: nil)!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(Self.stub.body.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}

    private static func readAll(_ stream: InputStream) -> Data {
        stream.open(); defer { stream.close() }
        var data = Data()
        var buf = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let n = stream.read(&buf, maxLength: buf.count)
            if n <= 0 { break }
            data.append(buf, count: n)
        }
        return data
    }
}

@Suite(.serialized) final class PostProcessorTests {
    private let processor = PostProcessor(promptCatalog: PromptCatalog(candidateURLs: [SharedSpecs.url("prompts.json")]))

    /// Registered once and never removed: the stub only answers host "stub.test", so other suites are unaffected.
    private static let registered: Void = { URLProtocol.registerClass(StubURLProtocol.self) }()

    init() { _ = Self.registered }

    private func settings(model: String = "test-model") -> UserSettings {
        var s = UserSettings()
        s.postProcessLevel = .medium
        s.postProcessProvider = .openaiCompatible
        s.customBaseUrl = "https://stub.test/v1/"
        s.customApiKey = "k"
        s.customLlmModel = model
        return s
    }

    private func chat(_ content: String) -> String {
        let escaped = String(data: try! JSONSerialization.data(withJSONObject: [content], options: [.fragmentsAllowed]), encoding: .utf8)!
        return #"{"choices":[{"message":{"content":\#(escaped.dropFirst().dropLast())}}]}"#
    }

    @Test func successReturnsTrimmedOutput() async {
        StubURLProtocol.reset(body: chat("  Cleaned.  "))
        let r = await processor.processDetailed(rawText: " hello ", settings: settings())
        #expect(r.text == "Cleaned.")
        #expect(r.applied)
        #expect(StubURLProtocol.requestCount == 1)
    }

    @Test func blankOutputIsNotApplied() async {
        // Regression: a blank answer used to be reported as applied.
        StubURLProtocol.reset(body: chat("   "))
        let r = await processor.processDetailed(rawText: "hello", settings: settings())
        #expect(r.text == "hello")
        #expect(!r.applied)
    }

    @Test func responseWithoutChoicesIsNotApplied() async {
        StubURLProtocol.reset(body: "{}")
        let r = await processor.processDetailed(rawText: "hello", settings: settings())
        #expect(r.text == "hello")
        #expect(!r.applied)
        #expect(r.error == nil)
    }

    @Test func httpErrorReturnsInputWithError() async {
        StubURLProtocol.reset(status: 500, body: "boom")
        let r = await processor.processDetailed(rawText: "hello", settings: settings())
        #expect(r.text == "hello")
        #expect(!r.applied)
        #expect(r.error?.contains("HTTP 500") == true)
    }

    @Test func blankModelNameFallsBackToDefault() async throws {
        StubURLProtocol.reset(body: chat("ok"))
        _ = await processor.processDetailed(rawText: "hello", settings: settings(model: "  "))
        let body = try #require(StubURLProtocol.lastRequestBody)
        let json = try #require(try JSONSerialization.jsonObject(with: body) as? [String: Any])
        let model = json["model"] as? String
        #expect(model == UserSettings().customLlmModel)
    }

    @Test func geminiExtractionReturnsEmptyWithoutCandidates() {
        #expect(PostProcessor.extractGeminiText(Data(#"{"candidates":[]}"#.utf8)) == "")
        #expect(PostProcessor.extractGeminiText(Data(#"{"candidates":[{"content":{"parts":[{"text":" a"},{"text":"b "}]}}]}"#.utf8)) == "ab")
    }
}
