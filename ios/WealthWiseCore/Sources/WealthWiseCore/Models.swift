import Foundation

/// Where a transaction came from.
public enum Source: String, Codable, Sendable {
    case gmail = "GMAIL", csv = "CSV", manual = "MANUAL"
}

/// What a transaction does to the user's money.
///
/// - `spend`: normal spending (positive) or income / refund (negative).
/// - `cashIn`: money moved into the cash wallet, e.g. an ATM withdrawal. It is not spending:
///   the cash payments made later from the wallet are the spending, so it is never counted twice.
/// - `drawing`: money the owner takes home from the business. Neither a business cost nor income.
public enum TxKind: String, Codable, Sendable, CaseIterable {
    case spend = "SPEND", cashIn = "CASH_IN", drawing = "DRAWING"

    public static func parse(_ raw: String?) -> TxKind? {
        guard let r = raw?.trimmingCharacters(in: .whitespaces).uppercased() else { return nil }
        return TxKind(rawValue: r)
    }
}

/// Which wallet paid: the bank (card / account, from email alerts) or cash in hand.
public enum Wallet: String, Codable, Sendable, CaseIterable {
    case bank = "BANK", cash = "CASH"

    public static func parse(_ raw: String?) -> Wallet? {
        guard let r = raw?.trimmingCharacters(in: .whitespaces).uppercased() else { return nil }
        return Wallet(rawValue: r)
    }
}

/// Whose money it is: the household's, or the user's own small business.
public enum Purpose: String, Codable, Sendable, CaseIterable {
    case personal = "PERSONAL", business = "BUSINESS"

    public static func parse(_ raw: String?) -> Purpose? {
        guard let r = raw?.trimmingCharacters(in: .whitespaces).uppercased() else { return nil }
        return Purpose(rawValue: r)
    }
}

/// Currencies the user can pick in Settings. Amounts are stored with 2 decimals for all of them.
public enum Currencies {
    public struct Info: Hashable, Sendable, Identifiable {
        public let code: String
        public let name: String
        public let decimals: Int
        public var id: String { code }

        public init(_ code: String, _ name: String, _ decimals: Int = 2) {
            self.code = code
            self.name = name
            self.decimals = decimals
        }
    }

    /// Every currency in everyday use, by code (same list as Android).
    public static let all: [Info] = [
        Info("AED", "UAE dirham"),
        Info("AFN", "Afghan afghani"),
        Info("ALL", "Albanian lek"),
        Info("AMD", "Armenian dram"),
        Info("ANG", "Netherlands Antillean guilder"),
        Info("AOA", "Angolan kwanza"),
        Info("ARS", "Argentine peso"),
        Info("AUD", "Australian dollar"),
        Info("AWG", "Aruban florin"),
        Info("AZN", "Azerbaijani manat"),
        Info("BAM", "Bosnian convertible mark"),
        Info("BBD", "Barbadian dollar"),
        Info("BDT", "Bangladeshi taka"),
        Info("BHD", "Bahraini dinar"),
        Info("BIF", "Burundian franc", 0),
        Info("BMD", "Bermudian dollar"),
        Info("BND", "Brunei dollar"),
        Info("BOB", "Bolivian boliviano"),
        Info("BRL", "Brazilian real"),
        Info("BSD", "Bahamian dollar"),
        Info("BTN", "Bhutanese ngultrum"),
        Info("BWP", "Botswana pula"),
        Info("BYN", "Belarusian ruble"),
        Info("BZD", "Belize dollar"),
        Info("CAD", "Canadian dollar"),
        Info("CDF", "Congolese franc"),
        Info("CHF", "Swiss franc"),
        Info("CLP", "Chilean peso", 0),
        Info("CNY", "Chinese yuan"),
        Info("COP", "Colombian peso"),
        Info("CRC", "Costa Rican colon"),
        Info("CUP", "Cuban peso"),
        Info("CVE", "Cape Verdean escudo"),
        Info("CZK", "Czech koruna"),
        Info("DJF", "Djiboutian franc", 0),
        Info("DKK", "Danish krone"),
        Info("DOP", "Dominican peso"),
        Info("DZD", "Algerian dinar"),
        Info("EGP", "Egyptian pound"),
        Info("ERN", "Eritrean nakfa"),
        Info("ETB", "Ethiopian birr"),
        Info("EUR", "Euro"),
        Info("FJD", "Fijian dollar"),
        Info("FKP", "Falkland Islands pound"),
        Info("GBP", "British pound"),
        Info("GEL", "Georgian lari"),
        Info("GHS", "Ghanaian cedi"),
        Info("GIP", "Gibraltar pound"),
        Info("GMD", "Gambian dalasi"),
        Info("GNF", "Guinean franc", 0),
        Info("GTQ", "Guatemalan quetzal"),
        Info("GYD", "Guyanese dollar"),
        Info("HKD", "Hong Kong dollar"),
        Info("HNL", "Honduran lempira"),
        Info("HTG", "Haitian gourde"),
        Info("HUF", "Hungarian forint"),
        Info("IDR", "Indonesian rupiah"),
        Info("ILS", "Israeli shekel"),
        Info("INR", "Indian rupee"),
        Info("IQD", "Iraqi dinar"),
        Info("IRR", "Iranian rial"),
        Info("ISK", "Icelandic krona", 0),
        Info("JMD", "Jamaican dollar"),
        Info("JOD", "Jordanian dinar"),
        Info("JPY", "Japanese yen", 0),
        Info("KES", "Kenyan shilling"),
        Info("KGS", "Kyrgyz som"),
        Info("KHR", "Cambodian riel"),
        Info("KMF", "Comorian franc", 0),
        Info("KPW", "North Korean won"),
        Info("KRW", "South Korean won", 0),
        Info("KWD", "Kuwaiti dinar"),
        Info("KYD", "Cayman Islands dollar"),
        Info("KZT", "Kazakhstani tenge"),
        Info("LAK", "Lao kip"),
        Info("LBP", "Lebanese pound"),
        Info("LKR", "Sri Lankan rupee"),
        Info("LRD", "Liberian dollar"),
        Info("LSL", "Lesotho loti"),
        Info("LYD", "Libyan dinar"),
        Info("MAD", "Moroccan dirham"),
        Info("MDL", "Moldovan leu"),
        Info("MGA", "Malagasy ariary"),
        Info("MKD", "Macedonian denar"),
        Info("MMK", "Myanmar kyat"),
        Info("MNT", "Mongolian tugrik"),
        Info("MOP", "Macanese pataca"),
        Info("MRU", "Mauritanian ouguiya"),
        Info("MUR", "Mauritian rupee"),
        Info("MVR", "Maldivian rufiyaa"),
        Info("MWK", "Malawian kwacha"),
        Info("MXN", "Mexican peso"),
        Info("MYR", "Malaysian ringgit"),
        Info("MZN", "Mozambican metical"),
        Info("NAD", "Namibian dollar"),
        Info("NGN", "Nigerian naira"),
        Info("NIO", "Nicaraguan cordoba"),
        Info("NOK", "Norwegian krone"),
        Info("NPR", "Nepalese rupee"),
        Info("NZD", "New Zealand dollar"),
        Info("OMR", "Omani rial"),
        Info("PAB", "Panamanian balboa"),
        Info("PEN", "Peruvian sol"),
        Info("PGK", "Papua New Guinean kina"),
        Info("PHP", "Philippine peso"),
        Info("PKR", "Pakistani rupee"),
        Info("PLN", "Polish zloty"),
        Info("PYG", "Paraguayan guarani", 0),
        Info("QAR", "Qatari riyal"),
        Info("RON", "Romanian leu"),
        Info("RSD", "Serbian dinar"),
        Info("RUB", "Russian ruble"),
        Info("RWF", "Rwandan franc", 0),
        Info("SAR", "Saudi riyal"),
        Info("SBD", "Solomon Islands dollar"),
        Info("SCR", "Seychellois rupee"),
        Info("SDG", "Sudanese pound"),
        Info("SEK", "Swedish krona"),
        Info("SGD", "Singapore dollar"),
        Info("SHP", "Saint Helena pound"),
        Info("SLE", "Sierra Leonean leone"),
        Info("SOS", "Somali shilling"),
        Info("SRD", "Surinamese dollar"),
        Info("SSP", "South Sudanese pound"),
        Info("STN", "Sao Tome dobra"),
        Info("SYP", "Syrian pound"),
        Info("SZL", "Swazi lilangeni"),
        Info("THB", "Thai baht"),
        Info("TJS", "Tajikistani somoni"),
        Info("TMT", "Turkmenistani manat"),
        Info("TND", "Tunisian dinar"),
        Info("TOP", "Tongan paanga"),
        Info("TRY", "Turkish lira"),
        Info("TTD", "Trinidad and Tobago dollar"),
        Info("TWD", "New Taiwan dollar"),
        Info("TZS", "Tanzanian shilling"),
        Info("UAH", "Ukrainian hryvnia"),
        Info("UGX", "Ugandan shilling", 0),
        Info("USD", "US dollar"),
        Info("UYU", "Uruguayan peso"),
        Info("UZS", "Uzbekistani som"),
        Info("VES", "Venezuelan bolivar"),
        Info("VND", "Vietnamese dong", 0),
        Info("VUV", "Vanuatu vatu", 0),
        Info("WST", "Samoan tala"),
        Info("XAF", "Central African CFA franc", 0),
        Info("XCD", "East Caribbean dollar"),
        Info("XOF", "West African CFA franc", 0),
        Info("XPF", "CFP franc", 0),
        Info("YER", "Yemeni rial"),
        Info("ZAR", "South African rand"),
        Info("ZMW", "Zambian kwacha"),
    ]

    private static let byCode = Dictionary(uniqueKeysWithValues: all.map { ($0.code, $0) })

    public static func info(_ code: String) -> Info? { byCode[code.uppercased()] }

    /// Decimals to show: 0 for currencies like JPY, otherwise 2. Unknown codes use 2.
    public static func decimals(_ code: String) -> Int { info(code)?.decimals ?? 2 }

    /// Currencies whose amounts are written with three decimals, so "KWD 12.500" is twelve and a half.
    private static let threeDecimals: Set<String> = ["BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND"]

    public static func usesThreeDecimals(_ code: String) -> Bool { threeDecimals.contains(code.uppercased()) }

    /// The currency of a country (ISO 3166 code such as "LK"), or nil when unknown.
    public static func forCountry(_ country: String?) -> String? {
        guard let country, country.count == 2 else { return nil }
        guard let code = Locale(identifier: "en_\(country.uppercased())").currency?.identifier.uppercased() else { return nil }
        return info(code) == nil ? nil : code
    }

    /// For the picker: matches the code or any part of the name ("rupee", "sri", "LKR").
    public static func search(_ query: String) -> [Info] {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        if q.isEmpty { return all }
        return all.filter { $0.code.lowercased().hasPrefix(q) || $0.name.lowercased().contains(q) }
    }

    /// A 3-letter ISO code, or nil.
    public static func normalize(_ raw: String) -> String? {
        let c = raw.trimmingCharacters(in: .whitespaces).uppercased()
        return c.count == 3 && c.allSatisfy({ $0.isASCII && $0.isUppercase && $0.isLetter }) ? c : nil
    }
}

/// A calendar day with no time zone, like Java's LocalDate.
public struct LocalDate: Hashable, Comparable, Codable, Sendable, CustomStringConvertible {
    public let year: Int
    public let month: Int
    public let day: Int

    public init(_ year: Int, _ month: Int, _ day: Int) {
        self.year = year
        self.month = month
        self.day = day
    }

    /// Returns nil when the day does not exist (e.g. 31 Feb).
    public static func valid(_ year: Int, _ month: Int, _ day: Int) -> LocalDate? {
        guard (1...12).contains(month), day >= 1, year > 0 else { return nil }
        var c = DateComponents()
        c.year = year; c.month = month; c.day = 1
        guard let first = LocalDate.calendar.date(from: c),
              let range = LocalDate.calendar.range(of: .day, in: .month, for: first),
              range.contains(day) else { return nil }
        return LocalDate(year, month, day)
    }

    static let calendar: Calendar = {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        return cal
    }()

    /// Today in the device's time zone.
    public static func today() -> LocalDate { from(Date(), timeZone: .current) }

    public static func from(_ date: Date, timeZone: TimeZone = .current) -> LocalDate {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let c = cal.dateComponents([.year, .month, .day], from: date)
        return LocalDate(c.year!, c.month!, c.day!)
    }

    /// Days since 1970-01-01 (same as Java's toEpochDay).
    public var epochDay: Int {
        var c = DateComponents()
        c.year = year; c.month = month; c.day = day
        let d = LocalDate.calendar.date(from: c)!
        return Int((d.timeIntervalSince1970 / 86_400).rounded(.down))
    }

    public init(epochDay: Int) {
        let d = Date(timeIntervalSince1970: TimeInterval(epochDay) * 86_400)
        self = LocalDate.from(d, timeZone: TimeZone(identifier: "UTC")!)
    }

    public func plusDays(_ n: Int) -> LocalDate { LocalDate(epochDay: epochDay + n) }

    /// Monday of this day's week.
    public var monday: LocalDate { plusDays(-(((epochDay + 3) % 7 + 7) % 7)) }

    public var isSunday: Bool { plusDays(-6) == monday }

    public func minusMonths(_ n: Int) -> LocalDate {
        let ym = yearMonth.minusMonths(n)
        return LocalDate(ym.year, ym.month, min(day, ym.lengthOfMonth))
    }

    public var yearMonth: YearMonth { YearMonth(year, month) }

    public static func < (a: LocalDate, b: LocalDate) -> Bool {
        (a.year, a.month, a.day) < (b.year, b.month, b.day)
    }

    /// ISO format, 2026-12-08.
    public var description: String { String(format: "%04d-%02d-%02d", year, month, day) }
}

public struct YearMonth: Hashable, Comparable, Codable, Sendable, CustomStringConvertible {
    public let year: Int
    public let month: Int

    public init(_ year: Int, _ month: Int) {
        self.year = year
        self.month = month
    }

    /// yyyyMM, e.g. 202612.
    public var key: Int { year * 100 + month }
    public init(key: Int) { self.init(key / 100, key % 100) }

    public static func now() -> YearMonth { LocalDate.today().yearMonth }

    public func plusMonths(_ n: Int) -> YearMonth {
        let total = year * 12 + (month - 1) + n
        return YearMonth(total / 12, total % 12 + 1)
    }

    public func minusMonths(_ n: Int) -> YearMonth { plusMonths(-n) }

    public var lengthOfMonth: Int {
        var c = DateComponents()
        c.year = year; c.month = month; c.day = 1
        let d = LocalDate.calendar.date(from: c)!
        return LocalDate.calendar.range(of: .day, in: .month, for: d)!.count
    }

    public var lastDay: LocalDate { LocalDate(year, month, lengthOfMonth) }

    /// The given day, or the last day of a shorter month.
    public func atDay(_ day: Int) -> LocalDate { LocalDate(year, month, min(max(day, 1), lengthOfMonth)) }

    public static func < (a: YearMonth, b: YearMonth) -> Bool { a.key < b.key }

    public var description: String { String(format: "%04d-%02d", year, month) }
}

/// Money is kept in minor units (cents) to avoid floating point errors.
public struct Money: Hashable, Sendable {
    public let minor: Int64
    public let currency: String

    public init(_ minor: Int64, _ currency: String = "AED") {
        self.minor = minor
        self.currency = currency
    }

    public static func zero(_ currency: String = "AED") -> Money { Money(0, currency) }

    public static func + (a: Money, b: Money) -> Money { Money(a.minor + b.minor, a.currency) }

    /// "AED 1,234.50"
    public func format() -> String { Money.format(minor, currency) }

    /// "AED 1,234.50", "JPY 1,235", "-LKR 20.00". Shows the currency's usual number of decimals.
    public static func format(_ minor: Int64, _ currency: String) -> String {
        let sign = minor < 0 ? "-" : ""
        let abs = minor.magnitude
        if Currencies.decimals(currency) == 0 { return "\(sign)\(currency) \(grouped((abs + 50) / 100))" }
        return "\(sign)\(currency) \(grouped(abs / 100)).\(String(format: "%02d", Int(abs % 100)))"
    }

    private static func grouped(_ n: UInt64) -> String {
        let digits = Array(String(n))
        var out = ""
        for (i, ch) in digits.enumerated() {
            if i > 0 && (digits.count - i) % 3 == 0 { out.append(",") }
            out.append(ch)
        }
        return out
    }
}

/// A transaction as understood by the core logic, before it is stored.
/// Positive amounts are spending; negative amounts are refunds / credits.
public struct ParsedTransaction: Hashable, Sendable {
    public var date: LocalDate
    public var amount: Money
    public var merchant: String
    public var category: String?
    public var source: Source
    public var sourceName: String?
    public var externalId: String?
    public var description: String?
    /// nil lets the app decide (an ATM withdrawal becomes `.cashIn` when that setting is on).
    public var kind: TxKind?
    public var wallet: Wallet
    /// The connected email account the transaction was synced from.
    public var account: String?
    /// RFC 822 Message-ID, so the same alert sent to two connected inboxes is stored once.
    public var fingerprint: String?
    /// nil lets the app decide (the merchant's rule, otherwise personal).
    public var purpose: Purpose?

    public init(
        date: LocalDate, amount: Money, merchant: String, category: String? = nil, source: Source,
        sourceName: String? = nil, externalId: String? = nil, description: String? = nil,
        kind: TxKind? = nil, wallet: Wallet = .bank, account: String? = nil, fingerprint: String? = nil,
        purpose: Purpose? = nil
    ) {
        self.kind = kind
        self.wallet = wallet
        self.account = account
        self.fingerprint = fingerprint
        self.purpose = purpose
        self.date = date
        self.amount = amount
        self.merchant = merchant
        self.category = category
        self.source = source
        self.sourceName = sourceName
        self.externalId = externalId
        self.description = description
    }
}

public struct BudgetStatus: Hashable, Sendable {
    public enum Level: Sendable { case ok, warning, over }

    public let category: String
    public let month: YearMonth
    public let limit: Money
    public let spent: Money

    public init(category: String, month: YearMonth, limit: Money, spent: Money) {
        self.category = category
        self.month = month
        self.limit = limit
        self.spent = spent
    }

    public var fraction: Double { limit.minor <= 0 ? 0 : Double(spent.minor) / Double(limit.minor) }

    public var level: Level {
        if fraction >= 1.0 { return .over }
        if fraction >= 0.8 { return .warning }
        return .ok
    }

    public var remaining: Money { Money(limit.minor - spent.minor, limit.currency) }
}
