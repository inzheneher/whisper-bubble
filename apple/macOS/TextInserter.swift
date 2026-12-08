import AppKit
import ApplicationServices
import Foundation

@MainActor
enum TextInserter {
    static var isAccessibilityTrusted: Bool {
        AXIsProcessTrusted()
    }

    static func requestAccessibilityPrompt() {
        let opts = ["AXTrustedCheckOptionPrompt": true] as CFDictionary
        _ = AXIsProcessTrustedWithOptions(opts)
    }

    static func openAccessibilitySettings() {
        if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility") {
            NSWorkspace.shared.open(url)
        }
    }

    static func insert(text: String, restoreClipboard: Bool) {
        guard !text.isEmpty else { return }
        let pb = NSPasteboard.general
        let previousString = restoreClipboard ? pb.string(forType: .string) : nil

        pb.clearContents()
        pb.setString(text, forType: .string)

        guard isAccessibilityTrusted else { return }

        // Brief delay so modifier keys (Right Shift + Cmd) settle and pasteboard syncs
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.08) {
            postCommandV()
            if restoreClipboard, let prev = previousString {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                    if pb.string(forType: .string) == text {
                        pb.clearContents()
                        pb.setString(prev, forType: .string)
                    }
                }
            }
        }
    }

    private static func postCommandV() {
        let vKeyCode: CGKeyCode = 9 // 'v'
        let src = CGEventSource(stateID: .hidSystemState)
        guard let keyDown = CGEvent(keyboardEventSource: src, virtualKey: vKeyCode, keyDown: true),
              let keyUp = CGEvent(keyboardEventSource: src, virtualKey: vKeyCode, keyDown: false) else {
            return
        }
        keyDown.flags = .maskCommand
        keyUp.flags = .maskCommand
        keyDown.post(tap: .cgAnnotatedSessionEventTap)
        keyUp.post(tap: .cgAnnotatedSessionEventTap)
    }
}
