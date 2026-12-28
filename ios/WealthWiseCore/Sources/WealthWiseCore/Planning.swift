import Foundation

// Mirrors Planning.kt: change both.

/// Money put into a savings goal on a day (negative = taken out).
public struct GoalDeposit: Hashable, Sendable {
    public let date: LocalDate
    public let minor: Int64

    public init(_ date: LocalDate, _ minor: Int64) {
        self.date = date
        self.minor = minor
    }
}

/// A savings goal with its deposits.
public struct GoalPlan: Hashable, Sendable {
    public let targetMinor: Int64
    public let targetDate: LocalDate?
    public let entries: [GoalDeposit]

    public init(targetMinor: Int64, targetDate: LocalDate?, entries: [GoalDeposit]) {
        self.targetMinor = targetMinor
        self.targetDate = targetDate
        self.entries = entries
    }

    public var savedMinor: Int64 { entries.reduce(0) { $0 + $1.minor } }
    public var remainingMinor: Int64 { max(targetMinor - savedMinor, 0) }
    public var reached: Bool { targetMinor > 0 && savedMinor >= targetMinor }
    public var fraction: Double { targetMinor <= 0 ? 0 : min(max(Double(savedMinor) / Double(targetMinor), 0), 1) }

    public func saved(in month: YearMonth) -> Int64 {
        entries.filter { $0.date.yearMonth == month }.reduce(0) { $0 + $1.minor }
    }

    /// What to save in `month` to reach the target on time, counting money already saved this month towards it.
    /// Zero without a target date. A date that has passed asks for everything that is left.
    public func needed(in month: YearMonth) -> Int64 {
        guard let end = targetDate?.yearMonth else { return 0 }
        let before = entries.filter { $0.date.yearMonth < month }.reduce(Int64(0)) { $0 + $1.minor }
        let left = max(targetMinor - before, 0)
        let months = Int64(max((end.year - month.year) * 12 + end.month - month.month + 1, 1))
        return (left + months - 1) / months
    }

    /// Money to keep out of "left to spend" this month: the plan, or more if more was saved.
    public func reserved(in month: YearMonth) -> Int64 { max(needed(in: month), saved(in: month), 0) }
}

public enum BillFrequency: String, CaseIterable, Sendable {
    case weekly = "WEEKLY", monthly = "MONTHLY", yearly = "YEARLY"

    public var label: String {
        switch self {
        case .weekly: return "Every week"
        case .monthly: return "Every month"
        case .yearly: return "Every year"
        }
    }
}

/// `anchorDay` is the day of the month the user chose, so a bill due on the 31st goes 31 Jan, 28 Feb, 31 Mar.
public struct BillPlan: Hashable, Sendable {
    public let amountMinor: Int64
    public let nextDue: LocalDate
    public let frequency: BillFrequency
    public let anchorDay: Int

    public init(amountMinor: Int64, nextDue: LocalDate, frequency: BillFrequency, anchorDay: Int? = nil) {
        self.amountMinor = amountMinor
        self.nextDue = nextDue
        self.frequency = frequency
        self.anchorDay = anchorDay ?? nextDue.day
    }

    public func due(after due: LocalDate) -> LocalDate {
        switch frequency {
        case .weekly: return due.plusDays(7)
        case .monthly: return due.yearMonth.plusMonths(1).atDay(anchorDay)
        case .yearly: return due.yearMonth.plusMonths(12).atDay(anchorDay)
        }
    }

    /// Money to put aside each day so the bill is covered when it comes.
    public var perDayMinor: Int64 {
        let days: Int64
        switch frequency {
        case .weekly: days = 7
        case .monthly: days = 30
        case .yearly: days = 365
        }
        return (amountMinor + days - 1) / days
    }

    /// Unpaid due dates up to and including `end`, overdue ones too.
    public func due(through end: LocalDate) -> [LocalDate] {
        var out: [LocalDate] = []
        var d = nextDue
        while d <= end && out.count < 500 {
            out.append(d)
            d = due(after: d)
        }
        return out
    }
}

/// What is left to spend this month after bills and savings. All amounts in the app currency.
public struct LeftToSpend: Hashable, Sendable {
    public let incomeMinor: Int64
    public let spentMinor: Int64
    public let billsMinor: Int64
    public let goalsMinor: Int64
    public let daysLeft: Int

    public var leftMinor: Int64 { incomeMinor - spentMinor - billsMinor - goalsMinor }

    /// Per day until the end of the month, today included. Never negative.
    public var perDayMinor: Int64 { max(leftMinor, 0) / Int64(max(daysLeft, 1)) }

    /// Income is the larger of what the user expects and what has already come in, so it works from the
    /// first day of the month. Nil when there is neither.
    ///
    /// People without a fixed salary pass their `average` day instead: income is then what came in so far
    /// plus an average day for each day after today.
    public static func compute(today: LocalDate, summary: MonthSummary, plannedIncomeMinor: Int64,
                               bills: [BillPlan], goals: [GoalPlan], average: AverageDay? = nil) -> LeftToSpend? {
        let month = today.yearMonth
        let income: Int64
        if let average {
            income = summary.incomeMinor + average.perDayMinor * Int64(month.lengthOfMonth - today.day)
        } else {
            income = max(plannedIncomeMinor, summary.incomeMinor)
        }
        guard income > 0 else { return nil }
        let end = month.lastDay
        return LeftToSpend(
            incomeMinor: income,
            spentMinor: summary.totalMinor,
            billsMinor: bills.reduce(Int64(0)) { $0 + $1.amountMinor * Int64($1.due(through: end).count) },
            goalsMinor: goals.reduce(Int64(0)) { $0 + $1.reserved(in: month) },
            daysLeft: month.lengthOfMonth - today.day + 1
        )
    }
}

/// Days in a row the user checked their spending.
public struct CheckInStreak: Hashable, Sendable {
    public let lastDay: LocalDate?
    public let count: Int
    public let best: Int

    public init(lastDay: LocalDate? = nil, count: Int = 0, best: Int = 0) {
        self.lastDay = lastDay
        self.count = count
        self.best = best
    }

    public func checkedIn(_ today: LocalDate) -> Bool { lastDay.map { $0 >= today } ?? false }

    /// The streak to show: it stays alive through today, and is 0 once a whole day was missed.
    public func current(_ today: LocalDate) -> Int { lastDay.map { $0 >= today.plusDays(-1) ? count : 0 } ?? 0 }

    public func checkIn(_ today: LocalDate) -> CheckInStreak {
        if checkedIn(today) { return self }
        let n = current(today) + 1
        return CheckInStreak(lastDay: today, count: n, best: max(best, n))
    }

    /// Only people who use the check-in are reminded, and not once they have been away for a week.
    public func remind(on day: LocalDate) -> Bool {
        guard let lastDay else { return false }
        return !checkedIn(day) && lastDay >= day.plusDays(-7)
    }
}

/// A transaction with its day, for the weekly recap.
public struct DatedItem: Hashable, Sendable {
    public let date: LocalDate
    public let item: SpendItem

    public init(_ date: LocalDate, _ item: SpendItem) {
        self.date = date
        self.item = item
    }
}

public struct WeeklyRecap: Hashable, Sendable {
    public struct Day: Hashable, Sendable {
        public let date: LocalDate
        public let minor: Int64
    }

    public let start: LocalDate
    public let totalMinor: Int64
    public let previousMinor: Int64
    public let count: Int
    public let byDay: [Day]
    public let topCategories: [NamedTotal]
    public let biggest: DatedItem?

    public var end: LocalDate { start.plusDays(6) }
    public var noSpendDays: Int { byDay.filter { $0.minor == 0 }.count }

    /// Change from the week before in whole percent, or nil when there is nothing to compare with.
    public var changePercent: Int? {
        previousMinor <= 0 ? nil : Int((totalMinor - previousMinor) * 100 / previousMinor)
    }

    /// Monday of the week to show: this week on Sunday, otherwise the last complete week.
    public static func week(for today: LocalDate) -> LocalDate {
        today.isSunday ? today.monday : today.monday.plusDays(-7)
    }

    /// Nil when nothing was spent in that week.
    public static func build(_ items: [DatedItem], start: LocalDate, currency: String) -> WeeklyRecap? {
        let personal = items.filter { $0.item.purpose == .personal }
        let spend = personal.filter { $0.item.kind == .spend && $0.item.amountMinor > 0 && $0.item.currency == currency }
        let end = start.plusDays(6)
        let week = spend.filter { $0.date >= start && $0.date <= end }
        guard !week.isEmpty else { return nil }
        let before = start.plusDays(-7)
        let previous = spend.filter { $0.date >= before && $0.date < start }
        let days: [Day] = (0..<7).map { n in
            let day = start.plusDays(n)
            let total = week.filter { $0.date == day }.reduce(Int64(0)) { $0 + $1.item.amountMinor }
            return Day(date: day, minor: total)
        }
        return WeeklyRecap(
            start: start,
            totalMinor: week.reduce(Int64(0)) { $0 + $1.item.amountMinor },
            previousMinor: previous.reduce(Int64(0)) { $0 + $1.item.amountMinor },
            count: week.count,
            byDay: days,
            topCategories: Array(Summaries.sumBy(week.map(\.item)) { $0.category }.prefix(3)),
            biggest: week.max { $0.item.amountMinor < $1.item.amountMinor }
        )
    }
}
