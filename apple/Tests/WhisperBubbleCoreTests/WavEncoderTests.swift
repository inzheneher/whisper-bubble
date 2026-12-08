import Foundation
import Testing
@testable import WhisperBubbleCore

@Suite struct WavEncoderTests {
    private func int32(_ d: Data, _ offset: Int) -> Int32 {
        d.subdata(in: offset..<offset + 4).withUnsafeBytes { Int32(littleEndian: $0.loadUnaligned(as: Int32.self)) }
    }

    private func int16(_ d: Data, _ offset: Int) -> Int16 {
        d.subdata(in: offset..<offset + 2).withUnsafeBytes { Int16(littleEndian: $0.loadUnaligned(as: Int16.self)) }
    }

    private func ascii(_ d: Data, _ offset: Int) -> String {
        String(decoding: d.subdata(in: offset..<offset + 4), as: UTF8.self)
    }

    @Test func headerDescribes16kHzMonoPcm16() {
        let wav = WavEncoder.encodePCM16(samples: [Float](repeating: 0, count: 10))
        #expect(wav.count == 44 + 20)
        #expect(ascii(wav, 0) == "RIFF")
        #expect(int32(wav, 4) == 36 + 20)
        #expect(ascii(wav, 8) == "WAVE")
        #expect(ascii(wav, 12) == "fmt ")
        #expect(int32(wav, 16) == 16)
        #expect(int16(wav, 20) == 1)
        #expect(int16(wav, 22) == 1)
        #expect(int32(wav, 24) == 16000)
        #expect(int32(wav, 28) == 32000)
        #expect(int16(wav, 32) == 2)
        #expect(int16(wav, 34) == 16)
        #expect(ascii(wav, 36) == "data")
        #expect(int32(wav, 40) == 20)
    }

    @Test func headerUsesGivenSampleRate() {
        let wav = WavEncoder.encodePCM16(samples: [0], sampleRate: 44100)
        #expect(int32(wav, 24) == 44100)
        #expect(int32(wav, 28) == 88200)
    }

    @Test func fieldsAreLittleEndianBytes() {
        // Raw bytes: pins the on-disk byte order independently of the helpers above.
        let wav = WavEncoder.encodePCM16(samples: [1])
        #expect(Array(wav[24..<28]) == [0x80, 0x3E, 0x00, 0x00]) // 16000
        #expect(Array(wav[44..<46]) == [0xFF, 0x7F])             // 32767
    }

    @Test func sizeFieldsMatchOutputLength() {
        let wav = WavEncoder.encodePCM16(samples: [Float](repeating: 0.1, count: 123))
        #expect(Int(int32(wav, 4)) == wav.count - 8)
        #expect(Int(int32(wav, 40)) == wav.count - 44)
    }

    @Test func nanBecomesSilence() {
        // Regression: NaN used to clamp to +1.0 and encode as 32767.
        let wav = WavEncoder.encodePCM16(samples: [.nan])
        #expect(int16(wav, 44) == 0)
    }

    @Test func emptyInputProducesHeaderOnly() {
        let wav = WavEncoder.encodePCM16(samples: [])
        #expect(wav.count == 44)
        #expect(int32(wav, 40) == 0)
    }

    @Test func samplesAreScaledAndClamped() {
        // Scaling truncates toward zero: 0.5 -> 16383, -0.5 -> -16383. Matches the Android encoder.
        let wav = WavEncoder.encodePCM16(samples: [0, 1, -1, 2, -2, 0.5, -0.5])
        let pcm = (0..<7).map { int16(wav, 44 + $0 * 2) }
        #expect(pcm == [0, 32767, -32767, 32767, -32767, 16383, -16383])
    }
}
