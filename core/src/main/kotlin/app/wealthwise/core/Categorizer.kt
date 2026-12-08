package app.wealthwise.core

/**
 * Picks a category for a transaction: user rules first, then keyword defaults.
 */
class Categorizer(private val userRules: Map<String, String> = emptyMap()) {

    fun categorize(merchant: String, description: String? = null): String {
        userRules[MerchantNormalizer.key(merchant)]?.let { return it }
        val text = "$merchant ${description.orEmpty()}".lowercase()
        for ((category, words) in DEFAULT_KEYWORDS) {
            if (words.any { text.contains(it) }) return category
        }
        return OTHER
    }

    companion object {
        const val OTHER = "Other"

        const val INCOME = "Income"
        const val REMITTANCE = "Remittance to Sri Lanka"

        /**
         * Paying off the credit card bill. Shown in the list, but never counted as spending,
         * because the card purchases it pays for are already counted.
         */
        const val CARD_PAYMENT = "Credit card payment"

        /** Categories that move money between your own accounts and are left out of spending totals. */
        val NON_SPENDING: Set<String> = setOf(CARD_PAYMENT)

        fun countsAsSpending(category: String): Boolean = category !in NON_SPENDING

        val DEFAULT_CATEGORIES = listOf(
            REMITTANCE, "Transfers", "Raffles & draws", "Cash withdrawal", "Mobile & internet",
            "Groceries", "Dining", "Transport", "Fuel", "Shopping", "Bills & Utilities",
            "Health", "Entertainment", "Subscriptions", "Travel", "Education", CARD_PAYMENT, INCOME, OTHER,
        )

        val DEFAULT_KEYWORDS: List<Pair<String, List<String>>> = listOf(
            INCOME to listOf("salary", "transfer in"),
            REMITTANCE to listOf("directremit", "remit", "sri lanka", "srilanka"),
            "Raffles & draws" to listOf("dream dubai", "mahzooz", "emirates draw", "big ticket", "raffle"),
            "Cash withdrawal" to listOf("atm", "cash withdrawal"),
            "Mobile & internet" to listOf("du prepaid", "du postpaid", "etisalat", "virgin mobile"),
            "Groceries" to listOf("carrefour", "lulu", "spinneys", "union coop", "nesto", "waitrose", "choithrams"),
            "Fuel" to listOf("enoc", "adnoc", "eppco", "emarat"),
            "Transport" to listOf("rta", "salik", "careem", "metro"),
            "Bills & Utilities" to listOf("dewa", "sewa", "addc", "empower", "ejari"),
            "Groceries" to listOf("keells", "cargills", "food city", "arpico", "glomark", "laugfs super", "supermarket", "grocery"),
            "Dining" to listOf("restaurant", "cafe", "coffee", "pizza", "kfc", "mcdonald", "burger", "uber eats", "pickme food", "bakery", "hotel de"),
            "Transport" to listOf("uber", "pickme", "taxi", "railway", "parking", "highway"),
            "Fuel" to listOf("fuel", "filling station", "ceypetco", "lanka ioc", "sinopec", "petrol"),
            "Bills & Utilities" to listOf("electricity", "water board", "nwsdb", "dialog", "mobitel", "hutch", "airtel", "leco"),
            "Subscriptions" to listOf("netflix", "spotify", "youtube", "apple.com", "google one", "google play", "icloud", "chatgpt"),
            "Health" to listOf("pharmacy", "hospital", "osu sala", "healthguard", "clinic", "asiri", "nawaloka", "durdans"),
            "Shopping" to listOf("daraz", "amazon", "aliexpress", "odel", "nolimit", "fashion bug", "abans", "singer", "softlogic"),
            "Entertainment" to listOf("cinema", "scope cinemas", "pvr", "steam", "playstation", "ticket"),
            "Travel" to listOf("airline", "srilankan", "booking.com", "agoda", "airbnb", "expedia"),
            "Education" to listOf("school", "university", "udemy", "coursera", "tuition"),
            "Transfers" to listOf("transfer", "ceft", "slips", "lankapay"),
        )
    }
}
