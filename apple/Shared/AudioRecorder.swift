import AVFoundation
import Foundation

public struct RecordedAudio: Sendable {
    public let samples: [Float]
    public let durationMs: Int64
}

public final class AudioRecorder: @unchecked Sendable {
    private let engine = AVAudioEngine()
    private let lock = NSLock()
    private var samples: [Float] = []
    private var startTime: Date?
    private var isRunning = false
    private var converter: AVAudioConverter?

    public var onAmplitude: ((Float) -> Void)?

    public init() {}

    public func start() throws {
        if isRunning { return }
        lock.lock()
        samples.removeAll(keepingCapacity: true)
        lock.unlock()

        let inputNode = engine.inputNode
        let inputFormat = inputNode.outputFormat(forBus: 0)
        guard inputFormat.sampleRate > 0 else {
            throw NSError(domain: "AudioRecorder", code: 1, userInfo: [NSLocalizedDescriptionKey: "No microphone input format"])
        }

        let targetFormat = AVAudioFormat(
            commonFormat: .pcmFormatFloat32,
            sampleRate: 16000,
            channels: 1,
            interleaved: false
        )!
        self.converter = AVAudioConverter(from: inputFormat, to: targetFormat)

        inputNode.removeTap(onBus: 0)
        inputNode.installTap(onBus: 0, bufferSize: 1024, format: inputFormat) { [weak self] buffer, _ in
            self?.processBuffer(buffer, targetFormat: targetFormat)
        }

        engine.prepare()
        try engine.start()
        startTime = Date()
        isRunning = true
    }

    public func snapshotSamples() -> [Float] {
        lock.lock()
        let copy = samples
        lock.unlock()
        return copy
    }

    public func stop() -> RecordedAudio {
        guard isRunning else {
            return RecordedAudio(samples: [], durationMs: 0)
        }
        isRunning = false
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()

        let durationMs = Int64(max(0, Date().timeIntervalSince(startTime ?? Date()) * 1000.0))
        lock.lock()
        let result = samples
        samples.removeAll(keepingCapacity: false)
        lock.unlock()
        onAmplitude?(0)
        return RecordedAudio(samples: result, durationMs: durationMs)
    }

    public func cancel() {
        _ = stop()
    }

    private func processBuffer(_ buffer: AVAudioPCMBuffer, targetFormat: AVAudioFormat) {
        guard let converter else { return }
        let ratio = targetFormat.sampleRate / buffer.format.sampleRate
        let outFrameCap = AVAudioFrameCount(Double(buffer.frameLength) * ratio) + 64
        guard let outBuf = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: outFrameCap) else { return }

        var error: NSError?
        var consumed = false
        converter.convert(to: outBuf, error: &error) { _, outStatus in
            if consumed {
                outStatus.pointee = .noDataNow
                return nil
            }
            consumed = true
            outStatus.pointee = .haveData
            return buffer
        }

        guard error == nil, let ch = outBuf.floatChannelData?[0] else { return }
        let count = Int(outBuf.frameLength)
        guard count > 0 else { return }

        var sumSq: Float = 0
        var chunk = [Float](repeating: 0, count: count)
        for i in 0..<count {
            let v = ch[i]
            chunk[i] = v
            sumSq += v * v
        }
        let rms = sqrt(sumSq / Float(count))
        let level = min(1.0, max(0.0, rms * 6.5))

        lock.lock()
        samples.append(contentsOf: chunk)
        lock.unlock()

        onAmplitude?(level)
    }
}
