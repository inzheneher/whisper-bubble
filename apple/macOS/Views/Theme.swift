import AppKit
import SwiftUI

enum MacTheme {
    static let greenBright = Color(red: 0x6B / 255.0, green: 0xF1 / 255.0, blue: 0x78 / 255.0)
    static let greenCore = Color(red: 0x28 / 255.0, green: 0xC8 / 255.0, blue: 0x40 / 255.0)
    static let greenDeep = Color(red: 0x14 / 255.0, green: 0x9E / 255.0, blue: 0x2A / 255.0)
    static let darkBg = Color(red: 0x0A / 255.0, green: 0x0E / 255.0, blue: 0x0C / 255.0)
    static let surface = Color(red: 0x11 / 255.0, green: 0x18 / 255.0, blue: 0x14 / 255.0)
    static let pillBg = Color(red: 0x0D / 255.0, green: 0x14 / 255.0, blue: 0x10 / 255.0)
}

struct WindowGlassBackdrop: NSViewRepresentable {
    func makeNSView(context: Context) -> NSVisualEffectView {
        let view = NSVisualEffectView()
        view.material = .hudWindow
        view.blendingMode = .behindWindow
        view.state = .active
        return view
    }

    func updateNSView(_ nsView: NSVisualEffectView, context: Context) {}
}

extension View {
    @ViewBuilder
    func liquidGlassCard(cornerRadius: CGFloat = 16, highlighted: Bool = false) -> some View {
        if #available(macOS 26.0, *) {
            self
                .background(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .fill(highlighted ? MacTheme.greenCore.opacity(0.14) : Color.white.opacity(0.03))
                )
                .glassEffect(
                    highlighted ? .regular.tint(MacTheme.greenCore.opacity(0.18)) : .regular,
                    in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .stroke(
                            highlighted ? MacTheme.greenCore.opacity(0.55) : Color.white.opacity(0.12),
                            lineWidth: 1
                        )
                )
        } else {
            self
                .background(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .fill(.ultraThinMaterial)
                        .overlay(
                            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                                .fill(highlighted ? MacTheme.greenCore.opacity(0.12) : Color.clear)
                        )
                )
                .overlay(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .stroke(
                            highlighted ? MacTheme.greenCore.opacity(0.5) : Color.white.opacity(0.12),
                            lineWidth: 1
                        )
                )
        }
    }

    @ViewBuilder
    func liquidGlassPill(interactive: Bool = false, tintGreen: Bool = false) -> some View {
        if #available(macOS 26.0, *) {
            let base: Glass = tintGreen ? .regular.tint(MacTheme.greenCore.opacity(0.14)) : .regular
            self
                .glassEffect(interactive ? base.interactive() : base, in: Capsule())
                .overlay(
                    Capsule()
                        .stroke(
                            tintGreen ? MacTheme.greenCore.opacity(0.75) : Color.white.opacity(0.16),
                            lineWidth: tintGreen ? 1.5 : 1.0
                        )
                )
        } else {
            self
                .background(Capsule().fill(.ultraThinMaterial))
                .overlay(
                    Capsule()
                        .stroke(
                            tintGreen ? MacTheme.greenCore.opacity(0.75) : Color.white.opacity(0.16),
                            lineWidth: tintGreen ? 1.5 : 1.0
                        )
                )
        }
    }
}
