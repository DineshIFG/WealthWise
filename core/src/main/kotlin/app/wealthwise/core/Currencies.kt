package app.wealthwise.core

/** Currencies the user can pick in Settings. Amounts are stored with 2 decimals for all of them. */
object Currencies {
    data class Info(val code: String, val name: String, val decimals: Int = 2)

    /** Every currency in everyday use, by code. */
    val all: List<Info> = listOf(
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
    )

    private val byCode = all.associateBy { it.code }

    fun info(code: String): Info? = byCode[code.uppercase()]

    /** Decimals to show: 0 for currencies like JPY, otherwise 2. Unknown codes use 2. */
    fun decimals(code: String): Int = info(code)?.decimals ?: 2

    /** A 3-letter ISO code, or null. */
    fun normalize(raw: String): String? = raw.trim().uppercase().takeIf { it.length == 3 && it.all { c -> c in 'A'..'Z' } }

    /** Currencies whose amounts are written with three decimals, so "KWD 12.500" is twelve and a half. */
    private val threeDecimals = setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")

    fun usesThreeDecimals(code: String): Boolean = code.uppercase() in threeDecimals

    /** The currency of a country (ISO 3166 code such as "LK"), or null when unknown. */
    fun forCountry(country: String?): String? {
        if (country == null || country.length != 2) return null
        val code = runCatching { java.util.Currency.getInstance(java.util.Locale("", country.uppercase()))?.currencyCode }.getOrNull()
        return code?.takeIf { info(it) != null }
    }

    /** For the picker: matches the code or any part of the name ("rupee", "sri", "LKR"). */
    fun search(query: String): List<Info> {
        val q = query.trim()
        if (q.isEmpty()) return all
        return all.filter { it.code.startsWith(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true) }
    }
}
