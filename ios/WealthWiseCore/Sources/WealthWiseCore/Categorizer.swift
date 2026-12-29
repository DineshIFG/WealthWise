import Foundation

/// Picks a category for a transaction: user rules first, then keyword defaults.
public struct Categorizer: Sendable {
    public static let other = "Other"
    public static let income = "Income"
    public static let remittance = "Remittance"

    /// Name of `remittance` before the app was made for every country; still found in old backups.
    public static let legacyRemittance = "Remittance to Sri Lanka"

    /// Current name for a category read from an old backup file.
    public static func currentName(_ category: String) -> String { category == legacyRemittance ? remittance : category }

    /// Starting categories for a new install, in any country. Others are added when a transaction needs them.
    public static let defaultCategories: [String] = [
        "Groceries", "Dining", "Transport", "Fuel", "Rent & housing", "Bills & Utilities", "Mobile & internet",
        "Shopping", "Health", "Family", "Education", "Entertainment", "Subscriptions", "Travel",
        "Transfers", Categorizer.remittance, "Cash withdrawal", Categorizer.income, Categorizer.other,
    ]

    public static let defaultKeywords: [(String, [String])] = [
        (Categorizer.income, ["salary", "transfer in"]),
        (Categorizer.remittance, ["directremit", "remit", "western union", "moneygram", "remitly"]),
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
        ("Groceries", ["walmart", "tesco", "aldi", "lidl", "sainsbury", "asda", "costco", "kroger", "whole foods", "woolworths", "coles", "bigbasket", "blinkit", "dmart", "fairprice"]),
        ("Dining", ["starbucks", "domino", "subway", "doordash", "deliveroo", "swiggy", "zomato", "foodpanda", "talabat", "just eat", "grubhub"]),
        ("Transport", ["lyft", "grab", "ola", "bolt", "indrive", "parking"]),
        ("Fuel", ["shell", "chevron", "exxon", "texaco", "indian oil", "bharat petroleum", "gas station"]),
        ("Mobile & internet", ["vodafone", "verizon", "t-mobile", "jio", "ooredoo", "zain", "broadband"]),
        ("Shopping", ["ebay", "flipkart", "shopee", "lazada", "noon", "ikea", "shein", "temu"]),
        ("Entertainment", ["disney", "xbox", "nintendo"]),
        ("Rent & housing", ["house rent", "rent payment", "landlord", "mortgage"]),
        ("Transfers", ["transfer", "ceft", "slips", "lankapay"]),
    ]

    /// Keywords match from the start of a word, so "atm" is not found in "treatment". Phrases ending in a
    /// very short word must also end there, so "transfer in" is not found in "transfer international".
    private static let patterns: [(String, [Rx])] = defaultKeywords.map { category, words in
        (category, words.map { w in
            let last = w.split(separator: " ").last ?? ""
            let end = last.count <= 4 ? "(?![a-z0-9])" : ""
            return Rx("(?<![a-z0-9])" + NSRegularExpression.escapedPattern(for: w) + end)
        })
    }

    private let userRules: [String: String]

    public init(userRules: [String: String] = [:]) {
        self.userRules = userRules
    }

    public func categorize(_ merchant: String, description: String? = nil) -> String {
        if let rule = userRules[MerchantNormalizer.key(merchant)] { return rule }
        let text = "\(merchant) \(description ?? "")".lowercased()
        for (category, words) in Categorizer.patterns where words.contains(where: { $0.contains(text) }) {
            return category
        }
        return Categorizer.other
    }
}
