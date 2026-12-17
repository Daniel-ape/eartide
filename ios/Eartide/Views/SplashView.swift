import SwiftUI

/// Start screen: the mark is drawn like waves rolling in, then fades to the app
struct SplashView: View {
    var onFinish: () -> Void
    @State private var shown = false
    @State private var leaving = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Color.black
            EartideMark(color: Themes.black.accent, size: 150, drawn: shown || reduceMotion)
        }
        .ignoresSafeArea()
        .opacity(leaving ? 0 : 1)
        .accessibilityHidden(true)
        .task {
            shown = true
            try? await Task.sleep(for: .milliseconds(1100))
            withAnimation(.easeOut(duration: 0.26)) { leaving = true }
            try? await Task.sleep(for: .milliseconds(270))
            onFinish()
        }
    }
}
