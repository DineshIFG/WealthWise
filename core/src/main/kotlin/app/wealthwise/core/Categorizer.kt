package app.wealthwise.core

/**
 * Picks a category for a transaction: user rules first, then keyword defaults.
 */
class Categorizer(private val userRules: Map<String, String> = emptyMap()) {

    fun categorize(merchant: String, description: String? = null): String {
        userRules[MerchantNormalizer.key(merchant)]?.let { return it }
        val text = "$merchant ${description.orEmpty()}".lowercase()
        for ((category, words) in PATTERNS) {
            if (words.any { it.containsMatchIn(text) }) return category
        }
        return OTHER
    }

    companion object {
        const val OTHER = "Other"

        const val INCOME = "Income"
        const val REMITTANCE = "Remittance"

        /** Name of [REMITTANCE] before the app was made for every country; still found in old backups. */
        const val LEGACY_REMITTANCE = "Remittance to Sri Lanka"

        /** Current name for a category read from an old backup file. */
        fun currentName(category: String): String = if (category == LEGACY_REMITTANCE) REMITTANCE else category

        /** Starting categories for a new install, in any country. Others are added when a transaction needs them. */
        val DEFAULT_CATEGORIES = listOf(
            "Groceries", "Dining", "Transport", "Fuel", "Rent & housing", "Bills & Utilities", "Mobile & internet",
            "Shopping", "Health", "Family", "Education", "Entertainment", "Subscriptions", "Travel",
            "Transfers", REMITTANCE, "Cash withdrawal", INCOME, OTHER,
        )

        val DEFAULT_KEYWORDS: List<Pair<String, List<String>>> = listOf(
            INCOME to listOf("salary", "transfer in"),
            REMITTANCE to listOf("directremit", "remit", "western union", "moneygram", "remitly"),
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
            // Common names worldwide.
            "Groceries" to listOf("walmart", "tesco", "aldi", "lidl", "sainsbury", "asda", "costco", "kroger", "whole foods", "woolworths", "coles", "bigbasket", "blinkit", "dmart", "fairprice"),
            "Dining" to listOf("starbucks", "domino", "subway", "doordash", "deliveroo", "swiggy", "zomato", "foodpanda", "talabat", "just eat", "grubhub"),
            "Transport" to listOf("lyft", "grab", "ola", "bolt", "indrive", "parking"),
            "Fuel" to listOf("shell", "chevron", "exxon", "texaco", "indian oil", "bharat petroleum", "gas station"),
            "Mobile & internet" to listOf("vodafone", "verizon", "t-mobile", "jio", "ooredoo", "zain", "broadband"),
            "Shopping" to listOf("ebay", "flipkart", "shopee", "lazada", "noon", "ikea", "shein", "temu"),
            "Entertainment" to listOf("disney", "xbox", "nintendo"),
            "Rent & housing" to listOf("house rent", "rent payment", "landlord", "mortgage"),
            "Transfers" to listOf("transfer", "ceft", "slips", "lankapay"),
        )

        /**
         * Keywords match from the start of a word, so "atm" is not found in "treatment". Phrases ending in a
         * very short word must also end there, so "transfer in" is not found in "transfer international".
         */
        private val PATTERNS: List<Pair<String, List<Regex>>> = DEFAULT_KEYWORDS.map { (category, words) ->
            category to words.map { w ->
                val end = if (w.substringAfterLast(' ').length <= 4) "(?![a-z0-9])" else ""
                Regex("(?<![a-z0-9])" + Regex.escape(w) + end)
            }
        }
    }
}
