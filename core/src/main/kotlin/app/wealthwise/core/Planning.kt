package app.wealthwise.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** A savings goal with its deposits (negative = money taken out). */
data class GoalPlan(
    val targetMinor: Long,
    val targetDate: LocalDate?,
    val entries: List<Pair<LocalDate, Long>>,
) {
    val savedMinor: Long get() = entries.sumOf { it.second }
    val remainingMinor: Long get() = (targetMinor - savedMinor).coerceAtLeast(0)
    val reached: Boolean get() = targetMinor > 0 && savedMinor >= targetMinor
    val fraction: Double get() = if (targetMinor <= 0) 0.0 else (savedMinor.toDouble() / targetMinor).coerceIn(0.0, 1.0)

    fun savedIn(month: YearMonth): Long = entries.filter { YearMonth.from(it.first) == month }.sumOf { it.second }

    /**
     * What to save in [month] to reach the target on time, counting money already saved this month towards it.
     * Zero without a target date. A date that has passed asks for everything that is left.
     */
    fun neededIn(month: YearMonth): Long {
        val end = targetDate ?: return 0
        val savedBefore = entries.filter { YearMonth.from(it.first) < month }.sumOf { it.second }
        val left = (targetMinor - savedBefore).coerceAtLeast(0)
        val months = (ChronoUnit.MONTHS.between(month, YearMonth.from(end)) + 1).coerceAtLeast(1)
        return (left + months - 1) / months
    }

    /** Money to keep out of "left to spend" this month: the plan, or more if more was saved. */
    fun reservedIn(month: YearMonth): Long = maxOf(neededIn(month), savedIn(month), 0)
}

enum class BillFrequency(val label: String) {
    WEEKLY("Every week"), MONTHLY("Every month"), YEARLY("Every year");

    companion object {
        fun parse(raw: String?): BillFrequency = entries.firstOrNull { it.name == raw } ?: MONTHLY
    }
}

/** [anchorDay] is the day of the month the user chose, so a bill due on the 31st goes 31 Jan, 28 Feb, 31 Mar. */
data class BillPlan(
    val amountMinor: Long,
    val nextDue: LocalDate,
    val frequency: BillFrequency,
    val anchorDay: Int = nextDue.dayOfMonth,
) {
    fun dueAfter(due: LocalDate): LocalDate = when (frequency) {
        BillFrequency.WEEKLY -> due.plusWeeks(1)
        BillFrequency.MONTHLY -> YearMonth.from(due).plusMonths(1).atAnchor()
        BillFrequency.YEARLY -> YearMonth.from(due).plusYears(1).atAnchor()
    }

    /** Money to put aside each day so the bill is covered when it comes. */
    val perDayMinor: Long
        get() {
            val days = when (frequency) { BillFrequency.WEEKLY -> 7L; BillFrequency.MONTHLY -> 30L; BillFrequency.YEARLY -> 365L }
            return (amountMinor + days - 1) / days
        }

    /** Unpaid due dates up to and including [end], overdue ones too. */
    fun dueThrough(end: LocalDate): List<LocalDate> = generateSequence(nextDue, ::dueAfter).takeWhile { it <= end }.take(500).toList()

    private fun YearMonth.atAnchor() = atDay(anchorDay.coerceIn(1, lengthOfMonth()))
}

/** What is left to spend this month after bills and savings. All amounts in the app currency. */
data class LeftToSpend(
    val incomeMinor: Long,
    val spentMinor: Long,
    val billsMinor: Long,
    val goalsMinor: Long,
    val daysLeft: Int,
) {
    val leftMinor: Long get() = incomeMinor - spentMinor - billsMinor - goalsMinor

    /** Per day until the end of the month, today included. Never negative. */
    val perDayMinor: Long get() = leftMinor.coerceAtLeast(0) / daysLeft.coerceAtLeast(1)

    companion object {
        /**
         * Income is the larger of what the user expects and what has already come in, so it works from the
         * first day of the month. Null when there is neither.
         *
         * People without a fixed salary pass their [average] day instead: income is then what came in so far
         * plus an average day for each day after today.
         */
        fun compute(
            today: LocalDate, summary: MonthSummary, plannedIncomeMinor: Long, bills: List<BillPlan>, goals: List<GoalPlan>,
            average: AverageDay? = null,
        ): LeftToSpend? {
            val month = YearMonth.from(today)
            val income = if (average != null) summary.incomeMinor + average.perDayMinor * (month.lengthOfMonth() - today.dayOfMonth)
            else maxOf(plannedIncomeMinor, summary.incomeMinor)
            if (income <= 0) return null
            return LeftToSpend(
                incomeMinor = income,
                spentMinor = summary.totalMinor,
                billsMinor = bills.sumOf { it.amountMinor * it.dueThrough(month.atEndOfMonth()).size },
                goalsMinor = goals.sumOf { it.reservedIn(month) },
                daysLeft = month.lengthOfMonth() - today.dayOfMonth + 1,
            )
        }
    }
}

/** Days in a row the user checked their spending. */
data class CheckInStreak(val lastDay: LocalDate? = null, val count: Int = 0, val best: Int = 0) {
    fun checkedIn(today: LocalDate): Boolean = lastDay != null && lastDay >= today

    /** The streak to show: it stays alive through today, and is 0 once a whole day was missed. */
    fun current(today: LocalDate): Int = if (lastDay != null && lastDay >= today.minusDays(1)) count else 0

    fun checkIn(today: LocalDate): CheckInStreak {
        if (checkedIn(today)) return this
        val n = current(today) + 1
        return CheckInStreak(today, n, maxOf(best, n))
    }

    /** Only people who use the check-in are reminded, and not once they have been away for a week. */
    fun remindOn(today: LocalDate): Boolean = lastDay != null && !checkedIn(today) && lastDay >= today.minusDays(7)
}

/** A transaction with its day, for the weekly recap. */
data class DatedItem(val date: LocalDate, val item: SpendItem)

data class WeeklyRecap(
    val start: LocalDate,
    val totalMinor: Long,
    val previousMinor: Long,
    val count: Int,
    val byDay: List<Pair<LocalDate, Long>>,
    val topCategories: List<Pair<String, Long>>,
    val biggest: DatedItem?,
) {
    val end: LocalDate get() = start.plusDays(6)
    val noSpendDays: Int get() = byDay.count { it.second == 0L }

    /** Change from the week before in whole percent, or null when there is nothing to compare with. */
    val changePercent: Int? get() = if (previousMinor <= 0) null else ((totalMinor - previousMinor) * 100 / previousMinor).toInt()

    companion object {
        /** Monday of the week to show: this week on Sunday, otherwise the last complete week. */
        fun weekFor(today: LocalDate): LocalDate {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return if (today.dayOfWeek == DayOfWeek.SUNDAY) monday else monday.minusWeeks(1)
        }

        /** Null when nothing was spent in that week. */
        fun build(items: List<DatedItem>, start: LocalDate, currency: String): WeeklyRecap? {
            val spend = items.filter { it.item.kind == TxKind.SPEND && it.item.purpose == Purpose.PERSONAL && it.item.amountMinor > 0 && it.item.currency == currency }
            val week = spend.filter { it.date in start..start.plusDays(6) }
            if (week.isEmpty()) return null
            return WeeklyRecap(
                start = start,
                totalMinor = week.sumOf { it.item.amountMinor },
                previousMinor = spend.filter { it.date in start.minusDays(7)..start.minusDays(1) }.sumOf { it.item.amountMinor },
                count = week.size,
                byDay = (0L..6L).map { d -> start.plusDays(d).let { day -> day to week.filter { it.date == day }.sumOf { it.item.amountMinor } } },
                topCategories = week.groupBy { it.item.category }.mapValues { (_, v) -> v.sumOf { it.item.amountMinor } }
                    .toList().sortedByDescending { it.second }.take(3),
                biggest = week.maxByOrNull { it.item.amountMinor },
            )
        }
    }
}
