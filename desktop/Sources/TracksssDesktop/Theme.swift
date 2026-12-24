import SwiftUI

enum Theme {
    static let background = Color(red: 0.070, green: 0.066, blue: 0.085)
    static let sidebar = Color(red: 0.088, green: 0.081, blue: 0.108)
    static let surface = Color(red: 0.104, green: 0.096, blue: 0.126)
    static let border = Color(red: 0.201, green: 0.185, blue: 0.228)
    static let primary = Color(red: 0.941, green: 0.925, blue: 0.960)
    static let secondary = Color(red: 0.664, green: 0.633, blue: 0.709)
    static let violet = Color(red: 0.730, green: 0.651, blue: 0.904)
    static let mint = Color(red: 0.548, green: 0.745, blue: 0.670)
    static let sand = Color(red: 0.810, green: 0.667, blue: 0.539)
}

struct Card<Content: View>: View {
    var padding: CGFloat = 20
    @ViewBuilder var content: Content

    var body: some View {
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(padding)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 2))
            .overlay { RoundedRectangle(cornerRadius: 2).strokeBorder(Theme.border, lineWidth: 1) }
    }
}

struct SectionHeading: View {
    let title: String
    var detail: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(title).font(.system(size: 16, weight: .semibold))
            if let detail { Text(detail).font(.system(size: 12)).foregroundStyle(Theme.secondary) }
        }
    }
}

struct QuietMessage: View {
    let icon: String
    let title: String
    let description: String

    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: icon).font(.system(size: 25, weight: .light)).foregroundStyle(Theme.violet)
            Text(title).font(.system(size: 16, weight: .semibold))
            Text(description).font(.system(size: 13)).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, minHeight: 140)
        .padding(20)
    }
}
