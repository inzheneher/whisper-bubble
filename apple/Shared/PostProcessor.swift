import Foundation

public struct PostProcessResult: Sendable {
    public let text: String
    public let applied: Bool
    public let error: String?
}

public final class PostProcessor: Sendable {
    private let promptCatalog: PromptCatalog

    public init(promptCatalog: PromptCatalog) {
        self.promptCatalog = promptCatalog
    }

    public func processDetailed(rawText: String, settings: UserSettings) async -> PostProcessResult {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return PostProcessResult(text: "", applied: false, error: nil) }
        if settings.postProcessLevel == .off || settings.postProcessProvider == .none {
            return PostProcessResult(text: trimmed, applied: false, error: nil)
        }
        let basePrompt = promptCatalog.systemPrompt(for: settings.postProcessLevel)
        if basePrompt.isEmpty {
            return PostProcessResult(text: trimmed, applied: false, error: nil)
        }
        let systemPrompt = buildEffectivePrompt(base: basePrompt, settings: settings)

        do {
            let cleaned: String
            switch settings.postProcessProvider {
            case .none:
                return PostProcessResult(text: trimmed, applied: false, error: nil)
            case .gemini:
                let key = settings.geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                if key.isEmpty { return PostProcessResult(text: trimmed, applied: false, error: nil) }
                let model = settings.geminiModel.trimmingCharacters(in: .whitespacesAndNewlines)
                cleaned = try await callGemini(
                    apiKey: key,
                    model: model.isEmpty ? "gemini-3.5-flash-lite" : model,
                    systemPrompt: systemPrompt,
                    userText: trimmed,
                    allowProfanity: settings.allowProfanity
                )
            case .openai:
                let key = settings.openAiApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                if key.isEmpty { return PostProcessResult(text: trimmed, applied: false, error: nil) }
                let model = settings.openAiLlmModel.trimmingCharacters(in: .whitespacesAndNewlines)
                cleaned = try await callOpenAICompatible(
                    baseUrl: "https://api.openai.com/v1",
                    apiKey: key,
                    model: model.isEmpty ? "gpt-4o-mini" : model,
                    systemPrompt: systemPrompt,
                    userText: trimmed
                )
            case .claude:
                let key = settings.claudeApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                if key.isEmpty { return PostProcessResult(text: trimmed, applied: false, error: nil) }
                let model = settings.claudeModel.trimmingCharacters(in: .whitespacesAndNewlines)
                cleaned = try await callClaude(
                    apiKey: key,
                    model: model.isEmpty ? "claude-3-5-haiku-latest" : model,
                    systemPrompt: systemPrompt,
                    userText: trimmed
                )
            case .openaiCompatible:
                let key = settings.customApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                let base = settings.customBaseUrl.trimmingCharacters(in: .whitespacesAndNewlines)
                if key.isEmpty || base.isEmpty { return PostProcessResult(text: trimmed, applied: false, error: nil) }
                let model = settings.customLlmModel.trimmingCharacters(in: .whitespacesAndNewlines)
                cleaned = try await callOpenAICompatible(
                    baseUrl: base,
                    apiKey: key,
                    model: model.isEmpty ? UserSettings().customLlmModel : model,
                    systemPrompt: systemPrompt,
                    userText: trimmed
                )
            }
            let final = cleaned.trimmingCharacters(in: .whitespacesAndNewlines)
            // A blank answer (empty content, no candidates, safety block) means nothing was applied.
            if final.isEmpty { return PostProcessResult(text: trimmed, applied: false, error: nil) }
            return PostProcessResult(text: final, applied: true, error: nil)
        } catch {
            return PostProcessResult(text: trimmed, applied: false, error: error.localizedDescription)
        }
    }

    private func buildEffectivePrompt(base: String, settings: UserSettings) -> String {
        var lines = [base]
        if settings.allowProfanity {
            lines.append("НЕ цензурируй и НЕ смягчай мат и ненормативную лексику — сохраняй их точно так, как сказал диктор, без звёздочек и эвфемизмов.")
        } else {
            lines.append("Аккуратно смягчай или убирай ненормативную лексику.")
        }
        let dict = settings.customDictionary.trimmingCharacters(in: .whitespacesAndNewlines)
        if !dict.isEmpty {
            lines.append("Словарь терминов и имён (пиши их точно так): \(dict)")
        }
        let custom = settings.customPostProcessPrompt.trimmingCharacters(in: .whitespacesAndNewlines)
        if !custom.isEmpty {
            lines.append("Дополнительные правила пользователя (строго соблюдай): \(custom)")
        }
        return lines.joined(separator: "\n")
    }

    private func callGemini(apiKey: String, model: String, systemPrompt: String, userText: String, allowProfanity: Bool) async throws -> String {
        var payload: [String: Any] = [
            "system_instruction": ["parts": [["text": systemPrompt]]],
            "contents": [["parts": [["text": userText]]]],
            "generationConfig": ["temperature": 0.1]
        ]
        if allowProfanity {
            payload["safetySettings"] = [
                ["category": "HARM_CATEGORY_HARASSMENT", "threshold": "BLOCK_NONE"],
                ["category": "HARM_CATEGORY_HATE_SPEECH", "threshold": "BLOCK_NONE"],
                ["category": "HARM_CATEGORY_SEXUALLY_EXPLICIT", "threshold": "BLOCK_NONE"],
                ["category": "HARM_CATEGORY_DANGEROUS_CONTENT", "threshold": "BLOCK_NONE"]
            ]
        }
        let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(model):generateContent?key=\(apiKey)")!
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: payload)

        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            let txt = String(data: data, encoding: .utf8) ?? ""
            throw NSError(domain: "PostProcessor", code: (resp as? HTTPURLResponse)?.statusCode ?? -1, userInfo: [NSLocalizedDescriptionKey: "Gemini HTTP \((resp as? HTTPURLResponse)?.statusCode ?? -1): \(txt.prefix(180))"])
        }
        return Self.extractGeminiText(data)
    }

    private func callOpenAICompatible(baseUrl: String, apiKey: String, model: String, systemPrompt: String, userText: String) async throws -> String {
        let payload: [String: Any] = [
            "model": model,
            "temperature": 0.1,
            "messages": [
                ["role": "system", "content": systemPrompt],
                ["role": "user", "content": userText]
            ]
        ]
        let url = URL(string: "\(baseUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/")))/chat/completions")!
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("Bearer \(apiKey)", forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: payload)

        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            let txt = String(data: data, encoding: .utf8) ?? ""
            throw NSError(domain: "PostProcessor", code: (resp as? HTTPURLResponse)?.statusCode ?? -1, userInfo: [NSLocalizedDescriptionKey: "OpenAI HTTP \((resp as? HTTPURLResponse)?.statusCode ?? -1): \(txt.prefix(180))"])
        }
        if let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
           let choices = root["choices"] as? [[String: Any]],
           let msg = choices.first?["message"] as? [String: Any],
           let content = msg["content"] as? String {
            return content
        }
        return ""
    }

    private func callClaude(apiKey: String, model: String, systemPrompt: String, userText: String) async throws -> String {
        let payload: [String: Any] = [
            "model": model,
            "max_tokens": 2048,
            "temperature": 0.1,
            "system": systemPrompt,
            "messages": [["role": "user", "content": userText]]
        ]
        let url = URL(string: "https://api.anthropic.com/v1/messages")!
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue(apiKey, forHTTPHeaderField: "x-api-key")
        req.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: payload)

        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            let txt = String(data: data, encoding: .utf8) ?? ""
            throw NSError(domain: "PostProcessor", code: (resp as? HTTPURLResponse)?.statusCode ?? -1, userInfo: [NSLocalizedDescriptionKey: "Claude HTTP \((resp as? HTTPURLResponse)?.statusCode ?? -1): \(txt.prefix(180))"])
        }
        if let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
           let content = root["content"] as? [[String: Any]] {
            return content.compactMap { $0["text"] as? String }.joined()
        }
        return ""
    }

    public static func extractGeminiText(_ data: Data) -> String {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let candidates = root["candidates"] as? [[String: Any]],
              let content = candidates.first?["content"] as? [String: Any],
              let parts = content["parts"] as? [[String: Any]] else { return "" }
        return parts.compactMap { $0["text"] as? String }.joined().trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
