import Foundation

private let aedAmount = Rx(#"AED\s?\(?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"#)

private func firstAed(_ text: String, after: Rx? = nil) -> Int64? {
    let m: Rx.Match?
    if let after {
        guard let start = after.find(text) else { return nil }
        m = aedAmount.find(text, from: start.end)
    } else {
        m = aedAmount.find(text)
    }
    return m?.group(1).flatMap(AmountParser.toMinor)
}

/// Emirates NBD emails (alert@, ATMBanking@, OnlineBanking@, CardPayment@).
///
/// - Credit card bill payments arrive as three emails (alert@ debit, OnlineBanking@ "Credit card payment",
///   CardPayment@ "Thank you for your Credit Card bill payment"). Only the CardPayment@ one is kept, because it
///   also comes when the bill is paid from elsewhere. It is stored as `.transfer` in
///   `Categorizer.cardPayment`: listed, but left out of spending totals, so card purchases are not counted twice.
/// - OnlineBanking@ "Local Bank Transfer" / "DirectRemit" emails repeat alert@ debits, so they are ignored.
/// - Payments made with the credit card (e.g. du) from OnlineBanking@ are kept as spending.
public struct EmiratesNbdParser: EmailTransactionParser {
    private static let machineRe = Rx(#"Machine location:\s*\*?([^\n*]+)"#, caseInsensitive: true)
    private static let atmAmountLabel = Rx("Amount:", caseInsensitive: true)
    private static let onlineAmountLabel = Rx("(Debit )?Amount:", caseInsensitive: true)
    private static let cardPaymentRe = Rx(
        #"Payment of\s*\*?\s*AED\s?([0-9][0-9,]*(?:\.[0-9]{1,2})?)\*?\s+towards your Credit Card ending\s*\*?\s*(\d{4})\*?(?:\s+on\s*\*?\s*(\d{2})/(\d{2})/(\d{4}))?"#,
        caseInsensitive: true)
    private static let trailingPayment = Rx(#"\s*payment\s*$"#, caseInsensitive: true)

    public init() {}

    public func matches(_ email: EmailMessage) -> Bool { email.from.lowercased().contains("emiratesnbd.com") }

    public func parse(_ email: EmailMessage) -> ParsedTransaction? {
        let from = email.from.lowercased()
        let text = "\(email.subject)\n\(email.body)"
        let lower = text.lowercased()
        if from.contains("cardpayment@") { return parseCardBillPayment(email, text) }
        if from.contains("statement@") { return nil }
        if from.contains("alert@") { return parseAlert(email, text, lower) }
        if from.contains("atmbanking@") { return parseAtm(email, text) }
        if from.contains("onlinebanking@") { return parseOnline(email, text) }
        return nil
    }

    private func parseAlert(_ email: EmailMessage, _ text: String, _ lower: String) -> ParsedTransaction? {
        if lower.contains("towards payment of your credit card") { return nil } // card bill payment: CardPayment@ email is kept
        guard let amount = firstAed(text) else { return nil }
        let credited = lower.contains("has been credited")
        let kind: (merchant: String, category: String?)
        if credited && lower.contains("salary") {
            kind = ("Salary", Categorizer.income)
        } else if credited {
            kind = ("Instant transfer in", Categorizer.income)
        } else if lower.contains("directremit") {
            kind = ("DirectRemit to Sri Lanka", Categorizer.remittance)
        } else if lower.contains("telegraphic") || lower.contains("local bank transfer") {
            kind = ("Local bank transfer", "Transfers")
        } else if lower.contains("deducted") || lower.contains("debited") {
            kind = ("Account debit", nil)
        } else {
            return nil
        }
        return tx(email, credited ? -amount : amount, kind.merchant, kind.category, "Emirates NBD alert")
    }

    private func parseCardBillPayment(_ email: EmailMessage, _ text: String) -> ParsedTransaction? {
        guard let m = Self.cardPaymentRe.find(text), let amount = m.group(1).flatMap(AmountParser.toMinor) else { return nil }
        var date = email.date
        if let d = m.group(3).flatMap({ Int($0) }), let mo = m.group(4).flatMap({ Int($0) }), let y = m.group(5).flatMap({ Int($0) }),
           let valid = LocalDate.valid(y, mo, d) {
            date = valid
        }
        var t = tx(email, amount, "Credit card \(m.group(2) ?? "") bill", Categorizer.cardPayment, "Emirates NBD card payment")
        t.date = date
        t.kind = .transfer
        return t
    }

    private func parseAtm(_ email: EmailMessage, _ text: String) -> ParsedTransaction? {
        guard let amount = firstAed(text, after: Self.atmAmountLabel) ?? firstAed(text) else { return nil }
        let place = Self.machineRe.find(text)?.group(1)?.trimmed()
        let merchant = (place ?? "").isEmpty ? "ATM withdrawal" : "ATM - \(MerchantNormalizer.clean(place!))"
        return tx(email, amount, merchant, "Cash withdrawal", "Emirates NBD ATM")
    }

    private func parseOnline(_ email: EmailMessage, _ text: String) -> ParsedTransaction? {
        let subject = email.subject.lowercased()
        if subject.contains("local bank transfer") || subject.contains("directremit") || subject.contains("credit card payment") {
            return nil
        }
        guard let amount = firstAed(text, after: Self.onlineAmountLabel) else { return nil }
        var merchant = Self.trailingPayment.replace(email.subject, with: "").trimmed()
        if merchant.isEmpty { merchant = "Online payment" }
        let category: String? = (subject.hasPrefix("du ") || subject == "du payment") ? "Mobile & internet" : nil
        return tx(email, amount, merchant.lowercased() == "du" ? "du" : merchant, category, "Emirates NBD online banking")
    }

    private func tx(_ email: EmailMessage, _ minor: Int64, _ merchant: String, _ category: String?, _ source: String) -> ParsedTransaction {
        ParsedTransaction(
            date: email.date,
            amount: Money(minor, "AED"),
            merchant: merchant,
            category: category,
            source: .gmail,
            sourceName: source,
            externalId: email.id,
            description: String(email.subject.prefix(200))
        )
    }
}

/// Dream Dubai "Order Confirmation" receipts.
public struct DreamDubaiParser: EmailTransactionParser {
    private static let totalRe = Rx(#"(?:grandTotal:\s*|Total\s*)AED\s?\(?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"#, caseInsensitive: true)
    private static let dateRe = Rx(#"Purchase Date:\s*\*?(\d{1,2}) ([A-Za-z]+) (\d{4})"#, caseInsensitive: true)
    private static let fullMonths = ["january", "february", "march", "april", "may", "june", "july",
                                     "august", "september", "october", "november", "december"]

    public init() {}

    public func matches(_ email: EmailMessage) -> Bool { email.from.lowercased().contains("dreamdubai.com") }

    public func parse(_ email: EmailMessage) -> ParsedTransaction? {
        if !email.subject.lowercased().contains("order") { return nil }
        guard let amount = Self.totalRe.findAll(email.body).last?.group(1).flatMap(AmountParser.toMinor) else { return nil }
        var date = email.date
        if let m = Self.dateRe.find(email.body),
           let mi = Self.fullMonths.firstIndex(of: m.group(2)!.lowercased()),
           let d = LocalDate.valid(Int(m.group(3)!)!, mi + 1, Int(m.group(1)!)!) {
            date = d
        }
        return ParsedTransaction(
            date: date,
            amount: Money(amount, "AED"),
            merchant: "Dream Dubai",
            category: "Raffles & draws",
            source: .gmail,
            sourceName: "Dream Dubai receipt",
            externalId: email.id,
            description: String(email.subject.prefix(200))
        )
    }
}
