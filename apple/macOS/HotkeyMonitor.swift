import AppKit
import Foundation
import WhisperBubbleCore

@MainActor
final class HotkeyMonitor {
    // macOS virtual key codes for right-side modifiers
    private let kRightCommand: UInt16 = 54
    private let kRightShift: UInt16 = 60
    private let kRightOption: UInt16 = 61
    private let kEscape: UInt16 = 53

    private var globalFlagsMonitor: Any?
    private var localFlagsMonitor: Any?
    private var globalKeyMonitor: Any?
    private var localKeyMonitor: Any?

    private var rightCmdDown = false
    private var rightShiftDown = false
    private var rightOptDown = false
    private var comboActive = false
    private var comboPressedAt: Date?
    private var isToggleSessionActive = false

    var presetProvider: () -> HotkeyPreset = { .rightShiftCommand }
    var modeProvider: () -> HotkeyMode = { .hybrid }
    var isRecordingProvider: () -> Bool = { false }

    var onStartRecording: (() -> Void)?
    var onStopRecording: (() -> Void)?
    var onCancelRecording: (() -> Void)?

    func start() {
        stop()
        globalFlagsMonitor = NSEvent.addGlobalMonitorForEvents(matching: .flagsChanged) { [weak self] event in
            Task { @MainActor in self?.handleFlags(event) }
        }
        localFlagsMonitor = NSEvent.addLocalMonitorForEvents(matching: .flagsChanged) { [weak self] event in
            Task { @MainActor in self?.handleFlags(event) }
            return event
        }
        globalKeyMonitor = NSEvent.addGlobalMonitorForEvents(matching: .keyDown) { [weak self] event in
            Task { @MainActor in self?.handleKeyDown(event) }
        }
        localKeyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { [weak self] event in
            Task { @MainActor in self?.handleKeyDown(event) }
            return event
        }
    }

    func stop() {
        [globalFlagsMonitor, localFlagsMonitor, globalKeyMonitor, localKeyMonitor]
            .compactMap { $0 }
            .forEach { NSEvent.removeMonitor($0) }
        globalFlagsMonitor = nil
        localFlagsMonitor = nil
        globalKeyMonitor = nil
        localKeyMonitor = nil
    }

    private func handleKeyDown(_ event: NSEvent) {
        if event.keyCode == kEscape && isRecordingProvider() {
            isToggleSessionActive = false
            onCancelRecording?()
        }
    }

    private func handleFlags(_ event: NSEvent) {
        let code = event.keyCode
        let flags = event.modifierFlags

        if code == kRightCommand {
            rightCmdDown = flags.contains(.command)
        } else if !flags.contains(.command) {
            rightCmdDown = false
        }

        if code == kRightShift {
            rightShiftDown = flags.contains(.shift)
        } else if !flags.contains(.shift) {
            rightShiftDown = false
        }

        if code == kRightOption {
            rightOptDown = flags.contains(.option)
        } else if !flags.contains(.option) {
            rightOptDown = false
        }

        let nowActive: Bool = switch presetProvider() {
        case .rightShiftCommand: rightShiftDown && rightCmdDown
        case .rightCommand: rightCmdDown && !rightShiftDown && !rightOptDown
        case .rightOption: rightOptDown && !rightShiftDown && !rightCmdDown
        case .rightShiftOption: rightShiftDown && rightOptDown
        }

        if nowActive && !comboActive {
            comboActive = true
            onComboDown()
        } else if !nowActive && comboActive {
            comboActive = false
            onComboUp()
        }
    }

    private func onComboDown() {
        let mode = modeProvider()
        let recording = isRecordingProvider()

        switch mode {
        case .hold:
            if !recording {
                comboPressedAt = Date()
                onStartRecording?()
            }
        case .toggle:
            if recording {
                isToggleSessionActive = false
                onStopRecording?()
            } else {
                isToggleSessionActive = true
                onStartRecording?()
            }
        case .hybrid:
            if recording && isToggleSessionActive {
                isToggleSessionActive = false
                onStopRecording?()
            } else if !recording {
                comboPressedAt = Date()
                isToggleSessionActive = false
                onStartRecording?()
            }
        }
    }

    private func onComboUp() {
        let mode = modeProvider()
        guard isRecordingProvider() else { return }

        switch mode {
        case .hold:
            onStopRecording?()
        case .toggle:
            break
        case .hybrid:
            let heldSeconds = Date().timeIntervalSince(comboPressedAt ?? Date())
            if heldSeconds >= 0.38 {
                isToggleSessionActive = false
                onStopRecording?()
            } else {
                // Quick tap keeps recording active until next tap
                isToggleSessionActive = true
            }
        }
    }
}
