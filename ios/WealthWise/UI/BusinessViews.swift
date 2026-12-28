import Charts
import SwiftData
import SwiftUI
import UIKit
import WealthWiseCore

/// Salary, daily income or a small business, as rows of a Form section.
struct IncomeTypeRows: View {
    let selected: IncomeType
    let onSelect: (IncomeType) -> Void

    var body: some View {
        ForEach(IncomeType.allCases, id: \.self) { t in
            Button { onSelect(t) } label: {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t.label)
                        Text(t.hint).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    if t == selected { Image(systemName: "checkmark").foregroundStyle(Palette.teal) }
                }
            }
            .foregroundStyle(.primary)
            .accessibilityAddTraits(t == selected ? .isSelected : [])
        }
    }
}

struct PurposePicker: View {
    @Binding var selection: Purpose

    var body: some View {
        Picker("Business or personal", selection: $selection) {
            Text("Business").tag(Purpose.business)
            Text("Personal").tag(Purpose.personal)
        }
        .pickerStyle(.segmented)
    }
}

struct WalletPicker: View {
    @Binding var selection: Wallet

    var body: some View {
        Picker("Cash or bank", selection: $selection) {
            Text("Cash").tag(Wallet.cash)
            Text("Card / bank").tag(Wallet.bank)
        }
        .pickerStyle(.segmented)
    }
}

private func differenceText(_ minor: Int64, _ currency: String) -> String {
    if minor == 0 { return "The cash is exactly right." }
    return minor < 0 ? "\(money(-minor, currency)) short." : "\(money(minor, currency)) more than expected."
}

/// Today's income for people paid by the day.
struct DailyIncomeSection: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query private var txs: [TxRecord]
    @State private var adding = false

    var body: some View {
        let cur = settings.currency
        let todays = txs.filter { $0.epochDay == state.today.epochDay && $0.txKind == .spend && $0.amountMinor < 0 && $0.currency == cur }
        let earned: Int64 = -todays.reduce(Int64(0)) { $0 + $1.amountMinor }
        Section("Earned today") {
            VStack(alignment: .leading, spacing: 8) {
                Text(money(earned, cur)).font(.title.bold()).foregroundStyle(earned > 0 ? Palette.positive : Color.primary)
                Button("+ Income") { adding = true }.buttonStyle(.borderedProminent)
            }
            .sheet(isPresented: $adding) { AddIncomeSheet() }
        }
    }
}

/// Today's profit, the business cash and the end-of-day count.
struct BusinessSection: View {
    let onAddCost: () -> Void
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query private var txs: [TxRecord]
    @Query private var bills: [BillRecord]
    @Query private var closes: [DayCloseRecord]
    @State private var sheet: SheetKind?

    private enum SheetKind: String, Identifiable {
        case income, home, close
        var id: String { rawValue }
    }

    private var cur: String { settings.currency }
    private var closedToday: DayCloseRecord? { closes.first { $0.epochDay == state.today.epochDay } }
    private var setAside: Int64 {
        bills.filter { $0.isBusiness && $0.currency == cur }.reduce(Int64(0)) { $0 + $1.plan.perDayMinor }
    }

    var body: some View {
        let cash = CashWallet.balance(txs.map(\.spendItem), currency: cur, purpose: .business)
        Section {
            VStack(alignment: .leading, spacing: 6) {
                numbers(cash)
                buttons
            }
            .sheet(item: $sheet) { kind in
                switch kind {
                case .income: AddIncomeSheet()
                case .home: TakeHomeSheet(cash: cash)
                case .close: CloseDaySheet(expected: expected(cash))
                }
            }
        } header: {
            HStack {
                Text("Business profit today")
                Spacer()
                streak
            }
        }
    }

    /// When counting again: what should have been there before the earlier correction.
    private func expected(_ cash: Int64) -> Int64 {
        guard let c = closedToday, c.linkId != nil else { return cash }
        return cash - c.differenceMinor
    }

    @ViewBuilder
    private var streak: some View {
        let days = settings.streak.current(state.today)
        if days > 0 { Text("\(days) day\(days == 1 ? "" : "s") in a row").foregroundStyle(Palette.positive).textCase(nil) }
    }

    @ViewBuilder
    private func numbers(_ cash: Int64) -> some View {
        let r = BusinessReport.build(txs.map(\.datedItem), start: state.today, end: state.today, currency: cur)
        Text(money(r.profitMinor, cur)).font(.title.bold()).foregroundStyle(profitColor(r.profitMinor))
        Text("Income \(money(r.incomeMinor, cur)) · costs \(money(r.costMinor, cur))").font(.subheadline)
        Text("Business cash: \(money(cash, cur))").font(.subheadline).foregroundStyle(cash < 0 ? Palette.danger : Color.primary)
        if setAside > 0 {
            Text("Put aside \(money(setAside, cur)) a day for the business bills in Plan.").font(.caption).foregroundStyle(.secondary)
        }
        if let c = closedToday {
            Text("Day closed. \(differenceText(c.differenceMinor, c.currency))").font(.caption)
        }
    }

    private func profitColor(_ minor: Int64) -> Color {
        if minor == 0 { return .primary }
        return minor < 0 ? Palette.danger : Palette.positive
    }

    private var buttons: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Button("+ Income") { sheet = .income }.buttonStyle(.borderedProminent)
                Button("+ Cost", action: onAddCost).buttonStyle(.bordered)
            }
            HStack(spacing: 18) {
                Button(closedToday == nil ? "Close the day" : "Count again") { sheet = .close }
                Button("Take home") { sheet = .home }
                Button("Report") { state.showReport = true }
            }
            .buttonStyle(.borderless)
        }
        .padding(.top, 4)
    }
}

/// Made to be quick: the amount is ready to type and everything else has a sensible default.
struct AddIncomeSheet: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var loaded = false
    @State private var amount = ""
    @State private var from = ""
    @State private var currency = ""
    @State private var date = Date()
    @State private var wallet: Wallet = .cash
    @State private var purpose: Purpose = .personal
    @FocusState private var amountFocused: Bool

    private var minor: Int64? { parseAmountField(amount).flatMap { $0 > 0 ? $0 : nil } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Amount (\(currency))", text: $amount).keyboardType(.decimalPad).focused($amountFocused)
                    WalletPicker(selection: $wallet)
                    if settings.incomeType == .business { PurposePicker(selection: $purpose) }
                }
                Section {
                    TextField("From (optional)", text: $from)
                    CurrencyPicker(title: "Currency", selection: $currency)
                    DatePicker("Date", selection: $date, in: ...Date(), displayedComponents: .date)
                }
            }
            .navigationTitle("Add income")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Add", action: save).disabled(minor == nil) }
            }
            .onAppear(perform: load)
        }
    }

    private func load() {
        // Also called when coming back from the currency list.
        guard !loaded else { return }
        loaded = true
        currency = settings.currency
        wallet = settings.incomeType == .monthly ? .bank : .cash
        purpose = settings.incomeType == .business ? .business : .personal
        amountFocused = true
    }

    private func save() {
        guard let minor else { return }
        Store(context: context).addIncome(date: LocalDate.from(date), amountMinor: minor, from: from, currency: currency,
                                          wallet: wallet, purpose: purpose)
        dismiss()
    }
}

private struct TakeHomeSheet: View {
    let cash: Int64
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var amount = ""
    @State private var wallet: Wallet = .cash

    private var minor: Int64? { parseAmountField(amount).flatMap { $0 > 0 ? $0 : nil } }

    private var note: String {
        guard wallet == .cash else { return "It is not a cost, so your profit stays right." }
        return "Moves from the business cash (\(money(cash, settings.currency))) to your own cash wallet. It is not a cost, so your profit stays right."
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Amount (\(settings.currency))", text: $amount).keyboardType(.decimalPad)
                    WalletPicker(selection: $wallet)
                } footer: {
                    Text(note)
                }
            }
            .navigationTitle("Take money home")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Take home") {
                        if let minor { Store(context: context).takeHome(amountMinor: minor, currency: settings.currency, wallet: wallet) }
                        dismiss()
                    }
                    .disabled(minor == nil)
                }
            }
        }
        .presentationDetents([.medium])
    }
}

private struct CloseDaySheet: View {
    let expected: Int64
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var amount = ""

    private var minor: Int64? { parseAmountField(amount).flatMap { $0 >= 0 ? $0 : nil } }

    var body: some View {
        let cur = settings.currency
        NavigationStack {
            Form {
                Section {
                    TextField("Cash counted (\(cur))", text: $amount).keyboardType(.decimalPad)
                    LabeledContent("There should be", value: money(expected, cur))
                    if let minor {
                        Text(differenceText(minor - expected, cur)).fontWeight(.semibold)
                            .foregroundStyle(minor < expected ? Palette.danger : Palette.positive)
                    }
                } header: {
                    Text("Count the business cash you have now")
                } footer: {
                    Text("Tomorrow starts from the amount you counted. A difference does not change your profit.")
                }
            }
            .navigationTitle("Close the day")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Done", action: close).disabled(minor == nil) }
            }
        }
        .presentationDetents([.medium, .large])
    }

    /// Counting the cash also counts as today's check-in.
    private func close() {
        guard let minor else { return }
        state.today = LocalDate.today()
        Store(context: context).closeDay(currency: settings.currency, countedMinor: minor)
        settings.checkIn(state.today)
        Task {
            if settings.checkInReminder { await BudgetNotifier.requestPermission() }
            await ReminderScheduler.refresh(context: WealthWiseApp.container.mainContext, settings: settings)
        }
        dismiss()
    }
}

// MARK: Report

/// The business by week or month, with a PDF to share.
struct ReportView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.dismiss) private var dismiss
    @Query private var txs: [TxRecord]
    @Query private var cats: [CategoryRecord]
    @State private var monthly = false
    @State private var back = 0 // how many weeks or months ago
    @State private var shared: SharedFile?

    private struct SharedFile: Identifiable {
        let url: URL
        var id: URL { url }
    }

    private var cur: String { settings.currency }

    private var report: BusinessReport {
        let items = txs.map(\.datedItem)
        if monthly { return BusinessReport.month(items, state.today.yearMonth.minusMonths(back), currency: cur) }
        return BusinessReport.week(items, monday: state.today.monday.plusDays(-7 * back), currency: cur)
    }

    private func title(_ r: BusinessReport) -> String {
        monthly ? r.start.yearMonth.title : "\(r.start.longTitle) to \(r.end.longTitle)"
    }

    var body: some View {
        let r = report
        NavigationStack {
            List {
                period(r)
                if r.isEmpty {
                    Text("Nothing recorded for the business in this time.").foregroundStyle(.secondary)
                } else {
                    totals(r)
                    chart(r)
                    costs(r)
                    Section {
                        Button("Share as PDF") { share(r) }
                    } footer: {
                        Text("Counts money on the day it is received or paid. Sales on credit count when they are paid.")
                    }
                }
            }
            .navigationTitle("Business report")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .sheet(item: $shared) { file in ActivityView(url: file.url) }
        }
        .tint(Palette.teal)
    }

    private func period(_ r: BusinessReport) -> some View {
        Section {
            Picker("Period", selection: $monthly) {
                Text("Week").tag(false)
                Text("Month").tag(true)
            }
            .pickerStyle(.segmented)
            .onChange(of: monthly) { _, _ in back = 0 }
            HStack {
                Button { back += 1 } label: { Image(systemName: "chevron.left") }.accessibilityLabel("Earlier")
                Spacer()
                Text(title(r)).font(.subheadline.bold())
                Spacer()
                Button { back -= 1 } label: { Image(systemName: "chevron.right") }.disabled(back == 0).accessibilityLabel("Later")
            }
            .buttonStyle(.borderless)
        }
    }

    private func totals(_ r: BusinessReport) -> some View {
        Section("Profit") {
            Text(money(r.profitMinor, cur)).font(.largeTitle.bold()).foregroundStyle(r.profitMinor < 0 ? Palette.danger : Palette.positive)
            if let before = r.previousProfitMinor {
                LabeledContent(monthly ? "Month before" : "Week before", value: money(before, cur))
            }
            LabeledContent("Income", value: money(r.incomeMinor, cur))
            LabeledContent("Costs", value: money(r.costMinor, cur))
            LabeledContent("Taken home", value: money(r.drawnMinor, cur))
            if let best = r.bestDay {
                LabeledContent("Best day", value: "\(best.date.shortTitle), \(money(best.minor, cur))")
            }
        }
    }

    private func chart(_ r: BusinessReport) -> some View {
        Section("Profit by day") {
            Chart(r.byDay, id: \.date) { d in
                BarMark(x: .value("Day", d.date.localDate, unit: .day), y: .value("Profit", Double(d.minor) / 100))
                    .foregroundStyle(d.minor < 0 ? Palette.danger : Palette.positive)
            }
            .frame(height: 180)
        }
    }

    @ViewBuilder
    private func costs(_ r: BusinessReport) -> some View {
        if !r.costsByCategory.isEmpty {
            Section("Costs") {
                ForEach(r.costsByCategory, id: \.name) { c in
                    HStack {
                        ColorDot(color: categoryColor(c.name, cats))
                        Text(c.name)
                        Spacer()
                        Text(money(c.minor, cur))
                    }
                }
            }
        }
    }

    private func share(_ r: BusinessReport) {
        do {
            shared = SharedFile(url: try ReportPdf.write(r, title: title(r), currency: cur))
        } catch {
            state.status = "Could not make the report: \(error.localizedDescription)"
        }
    }
}

/// The system share sheet.
private struct ActivityView: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

/// The business report as an A4 PDF, made on the phone.
@MainActor
enum ReportPdf {
    private static let page = CGRect(x: 0, y: 0, width: 595, height: 842)
    private static let margin: CGFloat = 48

    static func write(_ r: BusinessReport, title: String, currency: String) throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("business-report-\(r.start).pdf")
        let normal = UIFont.systemFont(ofSize: 12)
        let bold = UIFont.boldSystemFont(ofSize: 12)
        let heading = UIFont.boldSystemFont(ofSize: 15)
        try UIGraphicsPDFRenderer(bounds: page).writePDF(to: url) { pdf in
            pdf.beginPage()
            var y = margin

            func text(_ s: String, _ font: UIFont, _ height: CGFloat, value: String? = nil) {
                if y + height > page.height - margin {
                    pdf.beginPage()
                    y = margin
                }
                let style: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: UIColor.black]
                (s as NSString).draw(at: CGPoint(x: margin, y: y), withAttributes: style)
                if let value {
                    let width = (value as NSString).size(withAttributes: style).width
                    (value as NSString).draw(at: CGPoint(x: page.width - margin - width, y: y), withAttributes: style)
                }
                y += height
            }
            func line(_ label: String, _ minor: Int64, _ font: UIFont) { text(label, font, 20, value: money(minor, currency)) }

            text("Business report", UIFont.boldSystemFont(ofSize: 24), 34)
            text(title, normal, 32)
            line("Income", r.incomeMinor, normal)
            line("Costs", r.costMinor, normal)
            line("Profit", r.profitMinor, bold)
            if let before = r.previousProfitMinor { line("Profit in the period before", before, normal) }
            line("Taken home by the owner", r.drawnMinor, normal)
            if !r.costsByCategory.isEmpty {
                y += 12
                text("Costs by category", heading, 24)
                for c in r.costsByCategory { line(c.name, c.minor, normal) }
            }
            y += 12
            text("Profit by day", heading, 24)
            for d in r.byDay where d.minor != 0 { line(d.date.shortTitle, d.minor, normal) }
            y += 12
            text("Counts money on the day it is received or paid. Made with WealthWise from the owner's own records.",
                 UIFont.systemFont(ofSize: 10), 16)
        }
        return url
    }
}
