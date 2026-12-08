// swift-tools-version: 5.10
import Foundation
import PackageDescription

let appleDir = URL(fileURLWithPath: #filePath).deletingLastPathComponent().path
let repoRoot = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().path
let whisperBuildDir = "\(appleDir)/.build-whisper-macos"
let whisperInc = "\(repoRoot)/shared/whisper.cpp/include"
let ggmlInc = "\(repoRoot)/shared/whisper.cpp/ggml/include"

let package = Package(
    name: "WhisperBubbleApple",
    platforms: [
        .macOS(.v14)
    ],
    products: [
        .executable(name: "WhisperBubbleMac", targets: ["WhisperBubbleMac"])
    ],
    targets: [
        .systemLibrary(
            name: "CWhisper",
            path: "CWhisper"
        ),
        .target(
            name: "WhisperBubbleCore",
            dependencies: ["CWhisper"],
            path: "Shared",
            swiftSettings: [
                .unsafeFlags([
                    "-Xcc", "-I\(whisperInc)",
                    "-Xcc", "-I\(ggmlInc)"
                ])
            ],
            linkerSettings: [
                .unsafeFlags([
                    "-L\(whisperBuildDir)/src",
                    "-L\(whisperBuildDir)/ggml/src",
                    "-L\(whisperBuildDir)/ggml/src/ggml-metal",
                    "-L\(whisperBuildDir)/ggml/src/ggml-blas",
                    "-lwhisper",
                    "-lggml",
                    "-lggml-base",
                    "-lggml-cpu",
                    "-lggml-metal",
                    "-lggml-blas",
                    "-lc++"
                ]),
                .linkedFramework("Metal"),
                .linkedFramework("MetalKit"),
                .linkedFramework("Accelerate"),
                .linkedFramework("Foundation"),
                .linkedFramework("AVFoundation")
            ]
        ),
        .executableTarget(
            name: "WhisperBubbleMac",
            dependencies: ["WhisperBubbleCore"],
            path: "macOS",
            swiftSettings: [
                .unsafeFlags([
                    "-Xcc", "-I\(whisperInc)",
                    "-Xcc", "-I\(ggmlInc)"
                ])
            ],
            linkerSettings: [
                .linkedFramework("AppKit"),
                .linkedFramework("ApplicationServices"),
                .linkedFramework("Carbon")
            ]
        ),
        .testTarget(
            name: "WhisperBubbleCoreTests",
            dependencies: ["WhisperBubbleCore"],
            path: "Tests/WhisperBubbleCoreTests",
            swiftSettings: [
                .unsafeFlags([
                    "-Xcc", "-I\(whisperInc)",
                    "-Xcc", "-I\(ggmlInc)"
                ])
            ]
        )
    ]
)
