import Foundation

public final class CloudSttClient: Sendable {
    public init() {}

    public func transcribeOpenAICompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        language: String,
        samples: [Float]
    ) async throws -> String {
        let trimmedKey = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedKey.isEmpty else {
            throw NSError(domain: "CloudSTT", code: 1, userInfo: [NSLocalizedDescriptionKey: "API key is empty"])
        }

        let wav = WavEncoder.encodePCM16(samples: samples)
        let boundary = "Boundary-\(UUID().uuidString)"
        var body = Data()
        func appendField(_ name: String, _ value: String) {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"\(name)\"\r\n\r\n".data(using: .utf8)!)
            body.append("\(value)\r\n".data(using: .utf8)!)
        }

        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: audio/wav\r\n\r\n".data(using: .utf8)!)
        body.append(wav)
        body.append("\r\n".data(using: .utf8)!)
        appendField("model", model)
        appendField("response_format", "json")
        if !language.isEmpty && language != "auto" {
            appendField("language", language)
        }
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)

        let urlStr = "\(baseUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/")))/audio/transcriptions"
        var req = URLRequest(url: URL(string: urlStr)!)
        req.httpMethod = "POST"
        req.setValue("Bearer \(trimmedKey)", forHTTPHeaderField: "Authorization")
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        req.httpBody = body

        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            let txt = String(data: data, encoding: .utf8) ?? ""
            throw NSError(domain: "CloudSTT", code: (resp as? HTTPURLResponse)?.statusCode ?? -1, userInfo: [NSLocalizedDescriptionKey: "STT HTTP \((resp as? HTTPURLResponse)?.statusCode ?? -1): \(txt.prefix(180))"])
        }
        if let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
           let text = json["text"] as? String {
            return text.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return ""
    }

    public func transcribeGemini(settings: UserSettings, samples: [Float]) async throws -> String {
        let key = settings.geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else {
            throw NSError(domain: "CloudSTT", code: 1, userInfo: [NSLocalizedDescriptionKey: "Gemini API key is empty"])
        }
        let wav = WavEncoder.encodePCM16(samples: samples)
        let b64 = wav.base64EncodedString()
        let model = settings.geminiModel.trimmingCharacters(in: .whitespacesAndNewlines)
        let modelId = model.isEmpty ? "gemini-3.5-flash-lite" : model

        let payload: [String: Any] = [
            "contents": [[
                "parts": [
                    ["text": "Transcribe this audio verbatim into text. Return only the transcription without commentary."],
                    ["inline_data": ["mime_type": "audio/wav", "data": b64]]
                ]
            ]],
            "generationConfig": ["temperature": 0.0]
        ]

        let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(modelId):generateContent?key=\(key)")!
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: payload)

        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            let txt = String(data: data, encoding: .utf8) ?? ""
            throw NSError(domain: "CloudSTT", code: (resp as? HTTPURLResponse)?.statusCode ?? -1, userInfo: [NSLocalizedDescriptionKey: "Gemini STT HTTP \((resp as? HTTPURLResponse)?.statusCode ?? -1): \(txt.prefix(180))"])
        }
        return PostProcessor.extractGeminiText(data)
    }
}
