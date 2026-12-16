import SwiftUI

/// Start screen: the mark settles in on black, then fades to the app
struct SplashView: View {
    var onFinish: () -> Void
    @State private var shown = false
    @State private var leaving = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Color.black
            EartideMark(color: Themes.black.accent, size: 150)
                .scaleEffect(shown || reduceMotion ? 1 : 0.9)
                .opacity(shown ? 1 : 0)
        }
        .ignoresSafeArea()
        .opacity(leaving ? 0 : 1)
        .accessibilityHidden(true)
        .task {
            withAnimation(.timingCurve(0.16, 1, 0.3, 1, duration: 0.52)) { shown = true }
            try? await Task.sleep(for: .milliseconds(870))
            withAnimation(.easeOut(duration: 0.26)) { leaving = true }
            try? await Task.sleep(for: .milliseconds(270))
            onFinish()
        }
    }
}
