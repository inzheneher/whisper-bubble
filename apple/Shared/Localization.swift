import Foundation

public enum L10n {
    public static var isRussian: Bool {
        Locale.preferredLanguages.first?.lowercased().hasPrefix("ru") == true
    }

    public static func t(_ en: String, _ ru: String) -> String {
        isRussian ? ru : en
    }
}
