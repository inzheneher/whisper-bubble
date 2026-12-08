import AppKit
import SwiftUI
import WhisperBubbleCore

enum DictationPhase: Equatable {
    case idle
    case recording
    case transcribing
    case postProcessing
}

@MainActor
final class PillViewModel: ObservableObject {
    @Published var phase: DictationPhase = .idle
    @Published var style: BubbleAnimationStyle = .bars
    @Published var amplitude: Float = 0
    @Published var bars: [Float] = Array(repeating: 0.14, count: 7)
    @Published var liveText: String = ""
    @Published var statusMessage: String?

    var onStopTapped: (() -> Void)?
    var onCancelTapped: (() -> Void)?

    func pushAmplitude(_ amp: Float) {
        amplitude = amp
        var next = bars
        next.removeFirst()
        next.append(max(0.14, min(1.0, 0.14 + amp * 0.86)))
        bars = next
    }

    func reset() {
        amplitude = 0
        bars = Array(repeating: 0.14, count: 7)
        liveText = ""
        statusMessage = nil
    }
}

@MainActor
final class FloatingPillPanelController {
    private var panel: NSPanel?
    private let viewModel: PillViewModel

    init(viewModel: PillViewModel) {
        self.viewModel = viewModel
    }

    func show() {
        if panel == nil {
            createPanel()
        }
        positionBottomCenter()
        panel?.orderFrontRegardless()
    }

    func hide() {
        panel?.orderOut(nil)
    }

    private func createPanel() {
        let hosting = NSHostingView(rootView: FloatingPillView(vm: viewModel))
        let panel = NSPanel(
            contentRect: NSRect(x: 0, y: 0, width: 560, height: 230),
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.contentView = hosting
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.level = .floating
        panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .stationary]
        panel.ignoresMouseEvents = false
        self.panel = panel
    }

    private func positionBottomCenter() {
        guard let panel else { return }
        let screen = NSScreen.screens.first(where: { $0.frame.contains(NSEvent.mouseLocation) }) ?? NSScreen.main
        guard let visible = screen?.visibleFrame else { return }
        let w: CGFloat = 560
        let h: CGFloat = 230
        let x = visible.midX - w / 2.0
        let y = visible.minY + 18.0
        panel.setFrame(NSRect(x: x, y: y, width: w, height: h), display: true)
    }
}

struct FloatingPillView: View {
    @ObservedObject var vm: PillViewModel

    var body: some View {
        VStack(spacing: 8) {
            Spacer(minLength: 0)

            // Live streaming transcript bubble above the pill (Liquid Glass)
            if !vm.liveText.isEmpty && vm.phase != .idle {
                let displayText = vm.liveText.count > 340
                    ? "…" + String(vm.liveText.suffix(340))
                    : vm.liveText
                Text(displayText)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(Color.white.opacity(0.96))
                    .lineLimit(6)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .liquidGlassCard(cornerRadius: 14, highlighted: true)
                    .shadow(color: .black.opacity(0.32), radius: 12, y: 4)
                    .frame(maxWidth: 520)
            }

            // Main Liquid Glass pill
            HStack(spacing: 10) {
                if vm.phase == .recording {
                    Button(action: { vm.onCancelTapped?() }) {
                        Image(systemName: "xmark")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(.white.opacity(0.85))
                            .frame(width: 26, height: 26)
                            .background(Circle().fill(Color.white.opacity(0.14)))
                    }
                    .buttonStyle(.plain)
                }

                Group {
                    switch vm.phase {
                    case .recording:
                        VisualizerView(style: vm.style, bars: vm.bars, amplitude: vm.amplitude)
                            .frame(width: 112, height: 30)
                    case .transcribing:
                        HStack(spacing: 8) {
                            ProgressView()
                                .controlSize(.small)
                                .tint(MacTheme.greenBright)
                            Text(L10n.t("Transcribing…", "Распознаю…"))
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(.white)
                        }
                        .frame(minWidth: 112)
                    case .postProcessing:
                        HStack(spacing: 8) {
                            ProgressView()
                                .controlSize(.small)
                                .tint(MacTheme.greenCore)
                            Text(L10n.t("Polishing…", "Обрабатываю…"))
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(MacTheme.greenBright)
                        }
                        .frame(minWidth: 112)
                    case .idle:
                        EmptyView()
                    }
                }

                if vm.phase == .recording {
                    Button(action: { vm.onStopTapped?() }) {
                        ZStack {
                            Circle()
                                .fill(
                                    RadialGradient(
                                        colors: [MacTheme.greenBright, MacTheme.greenCore, MacTheme.greenDeep],
                                        center: .top,
                                        startRadius: 2,
                                        endRadius: 16
                                    )
                                )
                                .frame(width: 26, height: 26)
                            RoundedRectangle(cornerRadius: 2)
                                .fill(Color.white)
                                .frame(width: 8, height: 8)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .liquidGlassPill(interactive: true, tintGreen: true)
            .shadow(color: MacTheme.greenCore.opacity(0.28), radius: 16, y: 6)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding(.bottom, 4)
    }
}

struct VisualizerView: View {
    let style: BubbleAnimationStyle
    let bars: [Float]
    let amplitude: Float

    var body: some View {
        TimelineView(.animation) { timeline in
            let t = timeline.date.timeIntervalSinceReferenceDate
            Canvas { context, size in
                let cy = size.height / 2
                switch style {
                case .bars:
                    let weights: [CGFloat] = [0.55, 0.78, 0.95, 1.0, 0.95, 0.78, 0.55]
                    let count = min(bars.count, weights.count)
                    let barW: CGFloat = 5
                    let step = size.width / CGFloat(count)
                    for i in 0..<count {
                        let idle = 0.06 * sin(t * 5.0 + Double(i) * 0.8)
                        let norm = max(0.14, min(1.0, CGFloat(bars[i]) * weights[i] + idle))
                        let h = size.height * norm
                        let x = step * CGFloat(i) + (step - barW) / 2
                        let rect = CGRect(x: x, y: cy - h / 2, width: barW, height: h)
                        let path = Path(roundedRect: rect, cornerRadius: barW / 2)
                        context.fill(
                            path,
                            with: .linearGradient(
                                Gradient(colors: [MacTheme.greenBright, MacTheme.greenCore]),
                                startPoint: CGPoint(x: 0, y: 0),
                                endPoint: CGPoint(x: 0, y: size.height)
                            )
                        )
                    }
                case .wave:
                    let ampPx = size.height * 0.40 * (0.18 + CGFloat(amplitude) * 0.82)
                    drawWave(context: context, size: size, cy: cy, amp: ampPx * 0.7, freq: 2.3, phase: t * 5.5 + 1.0, color: MacTheme.greenBright.opacity(0.45), lineWidth: 2)
                    drawWave(context: context, size: size, cy: cy, amp: ampPx, freq: 3.0, phase: t * 7.0, color: MacTheme.greenBright, lineWidth: 2.6)
                case .pulse:
                    let cx = size.width / 2
                    let baseR: CGFloat = 8
                    let r1 = baseR * (1.2 + CGFloat(amplitude) * 0.9)
                    let r2 = baseR * (1.0 + CGFloat(amplitude) * 0.45)
                    context.fill(Path(ellipseIn: CGRect(x: cx - r1, y: cy - r1, width: r1 * 2, height: r1 * 2)), with: .color(MacTheme.greenBright.opacity(0.25)))
                    context.fill(Path(ellipseIn: CGRect(x: cx - r2, y: cy - r2, width: r2 * 2, height: r2 * 2)), with: .color(MacTheme.greenCore.opacity(0.45)))
                    context.fill(Path(ellipseIn: CGRect(x: cx - baseR, y: cy - baseR, width: baseR * 2, height: baseR * 2)), with: .color(MacTheme.greenBright))
                }
            }
        }
    }

    private func drawWave(context: GraphicsContext, size: CGSize, cy: CGFloat, amp: CGFloat, freq: Double, phase: Double, color: Color, lineWidth: CGFloat) {
        var path = Path()
        let steps = 36
        for i in 0...steps {
            let u = Double(i) / Double(steps)
            let x = CGFloat(u) * size.width
            let env = sin(u * .pi)
            let y = cy + CGFloat(sin(u * freq * 2.0 * .pi + phase) * env) * amp
            if i == 0 { path.move(to: CGPoint(x: x, y: y)) }
            else { path.addLine(to: CGPoint(x: x, y: y)) }
        }
        context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lineWidth, lineCap: .round, lineJoin: .round))
    }
}
