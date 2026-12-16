import SwiftUI

/// Settings > Appearance: Black or Dynamic
struct AppearanceView: View {
    @AppStorage("theme") private var theme = "black"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 8) {
                    ThemeOption(name: "Black", palette: Themes.black, on: theme != "dynamic") { theme = "black" }
                    ThemeOption(name: "Dynamic", palette: Themes.fromCover(hue: 251, saturation: 0.7), on: theme == "dynamic") { theme = "dynamic" }
                }
                .frame(maxWidth: 520)
                Text(theme == "dynamic" ? "Dynamic takes its colors from the cover you are playing. When nothing plays, the app is black."
                                        : "Black is always pure black with pink details.")
                    .font(.system(size: 15)).lineSpacing(3)
                    .foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 4)
            }
            .padding(16)
        }
        .frame(maxWidth: .infinity)
        .background(ScreenBackground())
        .navigationTitle("Appearance")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct ThemeOption: View {
    let name: String
    let palette: Palette
    let on: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 8) {
                    Capsule().fill(.white).frame(width: 54, height: 9).padding(.bottom, 2)
                    ForEach(0..<2, id: \.self) { _ in
                        HStack(spacing: 6) { block(22, 7); block(22, 7) }
                    }
                    block(40, 13).overlay(alignment: .leading) { Capsule().fill(palette.accent).frame(width: 46, height: 22).padding(.leading, 9) }
                    Spacer(minLength: 0)
                    Capsule().fill(palette.card2).frame(height: 20)
                }
                .padding(14)
                .frame(height: 230)
                .background(LinearGradient(colors: [palette.top, palette.bottom], startPoint: .top, endPoint: .bottom), in: shape(24))
                .overlay { shape(24).strokeBorder(.white.opacity(0.16), lineWidth: 1) }
                HStack(spacing: 9) {
                    Circle().strokeBorder(on ? Theme.accent : Theme.secondary, lineWidth: on ? 7 : 2).frame(width: 22, height: 22)
                    Text(name).font(.system(size: 16, weight: .semibold)).foregroundStyle(.white)
                }
                .frame(height: 48)
            }
            .padding(7)
            .overlay { shape(30).strokeBorder(on ? Theme.accent : .clear, lineWidth: 2.5) }
            .contentShape(Rectangle())
        }
        .buttonStyle(PressableStyle())
        .sensoryFeedback(.selection, trigger: on)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(name)
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }

    private func shape(_ r: CGFloat) -> RoundedRectangle { RoundedRectangle(cornerRadius: r, style: .continuous) }
    private func block(_ h: CGFloat, _ r: CGFloat) -> some View { shape(r).fill(palette.card2).frame(maxWidth: .infinity).frame(height: h) }
}
