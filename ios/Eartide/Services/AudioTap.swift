import AVFoundation
import MediaToolbox

/// Delat läge mellan ljudtråden och appen: hur starkt ljudet är just nu, och om rösterna ska förstärkas.
/// Ljudtråden skriver `level` och läser `boost`; små kapplöpningar spelar ingen roll här.
final class AudioTapState {
    var boost = false
    var level: Float = 1
    var isFloat = true
}

/// Lyssnar på ljudet medan det spelas (MTAudioProcessingTap):
/// - mäter ljudnivån, så att spelaren kan snabba på tysta partier (Hoppa över tystnad)
/// - förstärker och jämnar ut rösterna (Röstförstärkning): tysta röster lyfts, starka toppar trycks ner
enum AudioTap {
    /// Kopplar in lyssnaren på avsnittet. Spåret laddas först, så det sker i bakgrunden.
    static func attach(to item: AVPlayerItem, state: AudioTapState) {
        Task {
            guard let track = try? await item.asset.loadTracks(withMediaType: .audio).first else { return }
            let unmanagedState = Unmanaged.passRetained(state)
            var callbacks = MTAudioProcessingTapCallbacks(
                version: kMTAudioProcessingTapCallbacksVersion_0,
                clientInfo: unmanagedState.toOpaque(),
                init: { _, clientInfo, storageOut in
                    storageOut.pointee = clientInfo
                },
                finalize: { tap in
                    Unmanaged<AudioTapState>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).release()
                },
                prepare: { tap, _, format in
                    let s = Unmanaged<AudioTapState>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
                    let f = format.pointee
                    s.isFloat = f.mFormatID == kAudioFormatLinearPCM && (f.mFormatFlags & kAudioFormatFlagIsFloat) != 0 && f.mBitsPerChannel == 32
                },
                unprepare: nil,
                process: { tap, frames, _, bufferList, framesOut, flagsOut in
                    guard MTAudioProcessingTapGetSourceAudio(tap, frames, bufferList, flagsOut, nil, framesOut) == noErr else { return }
                    let s = Unmanaged<AudioTapState>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
                    guard s.isFloat else { s.level = 1; return }
                    let boost = s.boost
                    var sum: Float = 0
                    var count = 0
                    for buffer in UnsafeMutableAudioBufferListPointer(bufferList) {
                        guard let data = buffer.mData else { continue }
                        let n = Int(buffer.mDataByteSize) / MemoryLayout<Float>.size
                        let p = data.assumingMemoryBound(to: Float.self)
                        for i in 0..<n {
                            var x = p[i]
                            sum += x * x
                            if boost {
                                // Lyft (ca +8 dB) och mjuk begränsning så att inget slår i taket
                                x *= 2.5
                                x = x / (1 + abs(x) * 0.55)
                                p[i] = x
                            }
                        }
                        count += n
                    }
                    s.level = count > 0 ? (sum / Float(count)).squareRoot() : 0
                }
            )
            var tap: MTAudioProcessingTap?
            let status = MTAudioProcessingTapCreate(kCFAllocatorDefault, &callbacks, kMTAudioProcessingTapCreationFlag_PostEffects, &tap)
            guard status == noErr, let tap else {
                unmanagedState.release()
                return
            }
            let params = AVMutableAudioMixInputParameters(track: track)
            params.audioTapProcessor = tap
            let mix = AVMutableAudioMix()
            mix.inputParameters = [params]
            await MainActor.run { item.audioMix = mix }
        }
    }
}
