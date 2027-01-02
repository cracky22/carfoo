import SwiftUI
import UIKit

enum CarfooColors {
    static let orange = Color(hex: 0xFF9800)
    static let pink = Color(hex: 0xC2185B)
    static let red = Color(hex: 0xE64A19)
    static let primaryLight = Color(hex: 0x00838F)
    static let primaryDark = Color(hex: 0x4DD0E1)
    static let roadGray = Color(hex: 0x3A3A3A)

    static let reviewGradStartLight = Color(hex: 0xB2EBF2)
    static let reviewGradEndLight = Color(hex: 0xDAE2FF)
    static let reviewOnGradLight = Color(hex: 0x001F23)

    static let reviewGradStartDark = Color(hex: 0x004F58)
    static let reviewGradEndDark = Color(hex: 0x3A4664)
    static let reviewOnGradDark = Color(hex: 0x97F0FF)

    static func primary(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? primaryDark : primaryLight
    }

    static func reviewGradient(_ scheme: ColorScheme) -> LinearGradient {
        LinearGradient(
            colors: scheme == .dark
                ? [reviewGradStartDark, reviewGradEndDark]
                : [reviewGradStartLight, reviewGradEndLight],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    static func reviewOnGradient(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? reviewOnGradDark : reviewOnGradLight
    }
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

/// Haptic feedback matching Android View.hap(kind): 0=tick, 1=success, 2=error, 3=heavy
enum Haptics {
    static func play(_ kind: Int = 0) {
        switch kind {
        case 1:
            UINotificationFeedbackGenerator().notificationOccurred(.success)
        case 2:
            UINotificationFeedbackGenerator().notificationOccurred(.error)
        case 3:
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        default:
            UISelectionFeedbackGenerator().selectionChanged()
        }
    }
}
