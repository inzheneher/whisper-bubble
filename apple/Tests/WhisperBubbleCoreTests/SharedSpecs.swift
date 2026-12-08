import Foundation

/// Locates files in the repo-level `shared/` folder relative to this source file.
enum SharedSpecs {
    static func url(_ name: String) -> URL {
        // apple/Tests/WhisperBubbleCoreTests/SharedSpecs.swift -> repo root
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("shared/\(name)")
    }

    static func data(_ name: String) throws -> Data {
        let u = url(name)
        guard FileManager.default.fileExists(atPath: u.path) else {
            throw CocoaError(.fileNoSuchFile, userInfo: [NSFilePathErrorKey: u.path,
                NSLocalizedDescriptionKey: "shared/\(name) not found at \(u.path); was the test file moved?"])
        }
        return try Data(contentsOf: u)
    }
}
