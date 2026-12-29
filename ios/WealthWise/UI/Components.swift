import Charts
import SwiftUI
import WealthWiseCore

enum Palette {
    static let teal = Color(hex: 0x0F766E)
    static let warning = Color(hex: 0xF59E0B)
    static let danger = Color(hex: 0xDC2626)
    static let positive = Color(hex: 0x16A34A)
    static let other = Color(hex: 0x64748B)
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}

func money(_ minor: Int64, _ currency: String) -> String { Money.format(minor, currency) }

func categoryColor(_ name: String, _ categories: [CategoryRecord]) -> Color {
    categories.first { $0.name == name }.map { Color(hex: $0.colorHex) } ?? Palette.other
}

extension YearMonth {
    private static let names = Calendar(identifier: .gregorian).monthSymbols
    private static let short = Calendar(identifier: .gregorian).shortMonthSymbols
    var title: String { "\(YearMonth.names[month - 1]) \(year)" }
    var shortName: String { YearMonth.short[month - 1] }
}

extension LocalDate {
    /// "Mon, 8 Dec"
    var shortTitle: String {
        let f = DateFormatter()
        f.setLocalizedDateFormatFromTemplate("EEEdMMM")
        f.timeZone = TimeZone(identifier: "UTC")
        return f.string(from: Date(timeIntervalSince1970: TimeInterval(epochDay) * 86_400))
    }
}

extension LocalDate {
    /// The start of this day on the phone's clock, for date pickers and notifications.
    var localDate: Date {
        Calendar.current.date(from: DateComponents(year: year, month: month, day: day)) ?? Date()
    }

    /// "8 Dec 2026"
    var longTitle: String { localDate.formatted(.dateTime.day().month(.abbreviated).year()) }
}

struct MonthBar: View {
    @EnvironmentObject private var state: AppState

    var body: some View {
        HStack {
            Button { state.previousMonth() } label: { Image(systemName: "chevron.left") }
                .accessibilityLabel("Previous month")
            Spacer()
            Text(state.month.title).font(.headline)
            Spacer()
            Button { state.nextMonth() } label: { Image(systemName: "chevron.right") }
                .disabled(state.month >= YearMonth.now())
                .accessibilityLabel("Next month")
        }
        .buttonStyle(.borderless)
        .padding(.vertical, 4)
    }
}

struct ColorDot: View {
    let color: Color
    var size: CGFloat = 12
    var body: some View { Circle().fill(color).frame(width: size, height: size) }
}

/// "Cash", "To cash wallet" or the inbox a transaction was synced from.
func walletLabel(_ t: TxRecord) -> String? {
    if t.isCashIn { return t.isBusiness ? "Business cash" : "To cash wallet" }
    if t.paidWithCash { return "Cash" }
    return t.accountEmail
}

struct TransactionRow: View {
    let t: TxRecord
    let categories: [CategoryRecord]

    var body: some View {
        let income = t.amountMinor < 0 && !t.isCashIn
        let neutral = t.txKind != .spend // moved, not earned or spent
        let business: String? = t.isBusiness && !t.isCashIn ? "Business" : nil
        let detail = [t.category, t.date.shortTitle, walletLabel(t), business].compactMap { $0 }.joined(separator: " · ")
        HStack(spacing: 12) {
            ColorDot(color: categoryColor(t.category, categories), size: 14)
            VStack(alignment: .leading, spacing: 2) {
                Text(t.merchant).lineLimit(1)
                Text(detail).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            Text((income ? "+" : "") + money(neutral ? t.amountMinor : abs(t.amountMinor), t.currency))
                .fontWeight(.semibold)
                .foregroundStyle(neutral ? Color.secondary : (income ? Palette.positive : Color.primary))
        }
    }
}

/// Opens a searchable list of the world's currencies.
struct CurrencyPicker: View {
    let title: String
    @Binding var selection: String

    var body: some View {
        NavigationLink {
            CurrencyList(selection: $selection)
        } label: {
            LabeledContent(title, value: Currencies.info(selection).map { "\($0.code) · \($0.name)" } ?? selection)
        }
    }
}

private struct CurrencyList: View {
    @Binding var selection: String
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    var body: some View {
        List(Currencies.search(query)) { c in
            Button {
                selection = c.code
                dismiss()
            } label: {
                HStack {
                    Text("\(c.code) · \(c.name)")
                    Spacer()
                    if c.code == selection { Image(systemName: "checkmark") }
                }
            }
            .foregroundStyle(.primary)
        }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search, for example rupee")
        .navigationTitle("Currency")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct CategoryPicker: View {
    let title: String
    @Binding var selection: String
    let categories: [CategoryRecord]

    var body: some View {
        Picker(title, selection: $selection) {
            ForEach(categories) { c in
                Label { Text(c.name) } icon: { ColorDot(color: Color(hex: c.colorHex)) }.tag(c.name)
            }
        }
    }
}

/// Donut chart of category totals.
struct Donut: View {
    struct Slice: Identifiable {
        let name: String
        let color: Color
        let value: Int64
        var id: String { name }
    }

    let slices: [Slice]

    var body: some View {
        Chart {
            if slices.reduce(0, { $0 + $1.value }) <= 0 {
                SectorMark(angle: .value("Empty", 1), innerRadius: .ratio(0.65)).foregroundStyle(.gray.opacity(0.2))
            } else {
                ForEach(slices) { s in
                    SectorMark(angle: .value(s.name, Double(s.value)), innerRadius: .ratio(0.65), angularInset: 1)
                        .foregroundStyle(s.color)
                }
            }
        }
    }
}

/// Parses what the user typed in an amount field.
func parseAmountField(_ s: String) -> Int64? { AmountParser.toMinor(s) }
