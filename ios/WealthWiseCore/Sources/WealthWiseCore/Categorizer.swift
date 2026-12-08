import Foundation

/// Picks a category for a transaction: user rules first, then keyword defaults.
public struct Categorizer: Sendable {
    public static let other = "Other"
    public static let income = "Income"
    public static let remittance = "Remittance to Sri Lanka"
    /// Paying off the credit card bill. Shown in the list, but never counted as spending,
    /// because the card purchases it pays for are already counted.
    public static let cardPayment = "Credit card payment"
    /// Categories that move money between your own accounts and are left out of spending totals.
    public static let nonSpending: Set<String> = [cardPayment]

    public static func countsAsSpending(_ category: String) -> Bool { !nonSpending.contains(category) }

    public static let defaultCategories: [String] = [
        Categorizer.remittance, "Transfers", "Raffles & draws", "Cash withdrawal", "Mobile & internet", "Groceries", "Dining", "Transport", "Fuel", "Shopping", "Bills & Utilities", "Health", "Entertainment", "Subscriptions", "Travel", "Education", Categorizer.cardPayment, Categorizer.income, Categorizer.other,
    ]

    public static let defaultKeywords: [(String, [String])] = [
        (Categorizer.income, ["salary", "transfer in"]),
        (Categorizer.remittance, ["directremit", "remit", "sri lanka", "srilanka"]),
        ("Raffles & draws", ["dream dubai", "mahzooz", "emirates draw", "big ticket", "raffle"]),
        ("Cash withdrawal", ["atm", "cash withdrawal"]),
        ("Mobile & internet", ["du prepaid", "du postpaid", "etisalat", "virgin mobile"]),
        ("Groceries", ["carrefour", "lulu", "spinneys", "union coop", "nesto", "waitrose", "choithrams"]),
        ("Fuel", ["enoc", "adnoc", "eppco", "emarat"]),
        ("Transport", ["rta", "salik", "careem", "metro"]),
        ("Bills & Utilities", ["dewa", "sewa", "addc", "empower", "ejari"]),
        ("Groceries", ["keells", "cargills", "food city", "arpico", "glomark", "laugfs super", "supermarket", "grocery"]),
        ("Dining", ["restaurant", "cafe", "coffee", "pizza", "kfc", "mcdonald", "burger", "uber eats", "pickme food", "bakery", "hotel de"]),
        ("Transport", ["uber", "pickme", "taxi", "railway", "parking", "highway"]),
        ("Fuel", ["fuel", "filling station", "ceypetco", "lanka ioc", "sinopec", "petrol"]),
        ("Bills & Utilities", ["electricity", "water board", "nwsdb", "dialog", "mobitel", "hutch", "airtel", "leco"]),
        ("Subscriptions", ["netflix", "spotify", "youtube", "apple.com", "google one", "google play", "icloud", "chatgpt"]),
        ("Health", ["pharmacy", "hospital", "osu sala", "healthguard", "clinic", "asiri", "nawaloka", "durdans"]),
        ("Shopping", ["daraz", "amazon", "aliexpress", "odel", "nolimit", "fashion bug", "abans", "singer", "softlogic"]),
        ("Entertainment", ["cinema", "scope cinemas", "pvr", "steam", "playstation", "ticket"]),
        ("Travel", ["airline", "srilankan", "booking.com", "agoda", "airbnb", "expedia"]),
        ("Education", ["school", "university", "udemy", "coursera", "tuition"]),
        ("Transfers", ["transfer", "ceft", "slips", "lankapay"]),
    ]

    private let userRules: [String: String]

    public init(userRules: [String: String] = [:]) {
        self.userRules = userRules
    }

    public func categorize(_ merchant: String, description: String? = nil) -> String {
        if let rule = userRules[MerchantNormalizer.key(merchant)] { return rule }
        let text = "\(merchant) \(description ?? "")".lowercased()
        for (category, words) in Categorizer.defaultKeywords where words.contains(where: { text.contains($0) }) {
            return category
        }
        return Categorizer.other
    }
}
