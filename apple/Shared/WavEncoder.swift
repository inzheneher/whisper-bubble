import Foundation

public enum WavEncoder {
    public static func encodePCM16(samples: [Float], sampleRate: Int32 = 16000) -> Data {
        var pcm = Data(capacity: samples.count * 2)
        for s in samples {
            // NaN would otherwise clamp to +1.0 (a full-scale click); treat it as silence.
            let clamped: Float = s.isNaN ? 0 : max(-1.0, min(1.0, s))
            var v = Int16(clamped * 32767.0).littleEndian
            withUnsafeBytes(of: &v) { pcm.append(contentsOf: $0) }
        }

        let channels: Int16 = 1
        let bitsPerSample: Int16 = 16
        let byteRate = sampleRate * Int32(channels) * Int32(bitsPerSample) / 8
        let blockAlign = channels * bitsPerSample / 8
        let dataSize = Int32(pcm.count)
        let riffSize = dataSize + 36

        var wav = Data(capacity: 44 + pcm.count)
        wav.append("RIFF".data(using: .ascii)!)
        appendLE(&wav, riffSize)
        wav.append("WAVE".data(using: .ascii)!)
        wav.append("fmt ".data(using: .ascii)!)
        appendLE(&wav, Int32(16))
        appendLE(&wav, Int16(1))
        appendLE(&wav, channels)
        appendLE(&wav, sampleRate)
        appendLE(&wav, byteRate)
        appendLE(&wav, blockAlign)
        appendLE(&wav, bitsPerSample)
        wav.append("data".data(using: .ascii)!)
        appendLE(&wav, dataSize)
        wav.append(pcm)
        return wav
    }

    private static func appendLE<T: FixedWidthInteger>(_ data: inout Data, _ value: T) {
        var le = value.littleEndian
        withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
    }
}
