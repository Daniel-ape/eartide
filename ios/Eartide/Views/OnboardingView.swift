import SwiftUI

/// Welcome screen, shown the first time the app is opened
struct OnboardingView: View {
    var onFinish: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Spacer()
            EartideIcon(size: 104)
            Text("Welcome to Eartide")
                .font(.system(size: 40, weight: .bold)).tracking(-1.2)
                .frame(maxWidth: 320, alignment: .leading)
                .padding(.top, 34)
                .accessibilityAddTraits(.isHeader)
            Text("Podcasts and audiobooks in one place. No account needed.")
                .font(.system(size: 18)).lineSpacing(4)
                .foregroundStyle(Color(white: 0.71))
                .frame(maxWidth: 320, alignment: .leading)
                .padding(.top, 14)
            Spacer()
            Button(action: onFinish) {
                Text("Get started")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(Themes.black.onAccent)
                    .frame(maxWidth: .infinity)
                    .frame(height: 56)
                    .background(Themes.black.accent, in: Capsule())
            }
            .buttonStyle(PressableStyle())
        }
        .foregroundStyle(.white)
        .frame(maxWidth: 460)
        .padding(.horizontal, 26)
        .padding(.bottom, 22)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.black.ignoresSafeArea())
    }
}
