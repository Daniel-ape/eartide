import SwiftUI
import UIKit

/// The colors the app is drawn with
struct Palette: Equatable {
    var top, bottom, accent, onAccent, card, card2, line, secondary, mini: Color
}

/// The theme in use. Pages read their colors through `Theme`, and are drawn again when the palette changes.
@Observable
final class Themes {
    static let shared = Themes()
    private(set) var palette = Themes.black

    func change(to new: Palette) {
        guard new != palette else { return }
        withAnimation(.easeInOut(duration: 0.45)) { palette = new }
    }

    private static func hex(_ v: UInt32) -> Color {
        Color(.sRGB, red: Double(v >> 16 & 255) / 255, green: Double(v >> 8 & 255) / 255, blue: Double(v & 255) / 255)
    }

    /// Black: always pure black with pink details
    static let black = Palette(
        top: .black, bottom: .black, accent: hex(0xFF86B4), onAccent: hex(0x1B0410),
        card: hex(0x0D0D0F), card2: hex(0x1C1C20), line: hex(0x242428), secondary: hex(0xA0A0A6), mini: hex(0x19191D))

    /// Dynamic: built from the hue (0...360) of the cover that is playing
    static func fromCover(hue: Double, saturation: Double) -> Palette {
        let gray = saturation < 0.12
        let s = gray ? saturation : min(0.8, max(0.55, saturation))
        let top = rgb(hue, s, 0.44), bottom = rgb(hue, s, 0.13)
        let mid = mix(top, bottom, 0.5)
        return Palette(
            top: color(top), bottom: color(bottom),
            accent: gray ? hex(0xE9E9EE) : color(rgb(hue, 0.28, 1)), onAccent: color(rgb(hue, s, 0.12)),
            card: color(mix(mid, [1, 1, 1], 0.08)), card2: color(mix(mid, [1, 1, 1], 0.15)),
            line: .white.opacity(0.14), secondary: hex(0xD3D0DA), mini: color(mix(bottom, [1, 1, 1], 0.10)))
    }

    private static func color(_ c: [Double]) -> Color { Color(.sRGB, red: c[0], green: c[1], blue: c[2]) }
    private static func mix(_ a: [Double], _ b: [Double], _ f: Double) -> [Double] { zip(a, b).map { $0 + ($1 - $0) * f } }
    private static func rgb(_ h: Double, _ s: Double, _ v: Double) -> [Double] {
        [5.0, 3.0, 1.0].map { n in
            let k = (n + h / 60).truncatingRemainder(dividingBy: 6)
            return v - v * s * max(0, min(k, 4 - k, 1))
        }
    }
}

/// Finds the strongest hue in a cover. Colorful pixels count more than gray, black and white ones.
func coverPalette(_ url: String?) async -> Palette? {
    guard let url, !url.isEmpty, let image = await ImageCache.shared.load(url, maxPixel: 160), let cg = image.cgImage else { return nil }
    return await Task.detached(priority: .userInitiated) { () -> Palette? in
        let n = 24
        var px = [UInt8](repeating: 0, count: n * n * 4)
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(data: &px, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4, space: space,
                                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
        ctx.interpolationQuality = .medium
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n))
        ctx.flush()
        let bytes = ctx.data.map { Array(UnsafeBufferPointer(start: $0.assumingMemoryBound(to: UInt8.self), count: n * n * 4)) } ?? px
        var weight = [Double](repeating: 0, count: 24), sat = weight, hue = weight
        for i in 0..<(n * n) {
            let r = Double(bytes[i * 4]) / 255, g = Double(bytes[i * 4 + 1]) / 255, b = Double(bytes[i * 4 + 2]) / 255
            let hi = max(r, g, b), d = hi - min(r, g, b)
            guard d >= 0.08 else { continue }   // saturation x brightness
            var h = hi == r ? (g - b) / d : (hi == g ? (b - r) / d + 2 : (r - g) / d + 4)
            h = (h < 0 ? h + 6 : h) * 60
            let k = min(23, Int(h / 15))
            weight[k] += d; sat[k] += d / hi * d; hue[k] += h * d
        }
        guard let best = weight.indices.max(by: { weight[$0] < weight[$1] }), weight[best] >= 6 else {
            return Themes.fromCover(hue: 0, saturation: 0.03)   // Almost no color at all
        }
        return Themes.fromCover(hue: hue[best] / weight[best], saturation: sat[best] / weight[best])
    }.value
}
