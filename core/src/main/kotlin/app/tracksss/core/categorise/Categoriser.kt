package app.tracksss.core.categorise

private val companyWords = setOf("PVT", "PRIVATE", "LTD", "LIMITED", "LLP", "INC")
private val separators = Regex("""[^\p{L}\p{M}\p{N}&]+""")

/**
 * One key for the different ways a merchant's name appears in alerts, or null when there is no usable name.
 * "Swiggy Limited" and "swiggy@okbank" both become "SWIGGY".
 */
fun merchantKey(name: String?): String? {
    val words = name.orEmpty().substringBefore('@').uppercase().split(separators).filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    val meaningful = words.filterNot { word -> word in companyWords || word.all(Char::isDigit) }
    return meaningful.ifEmpty { words }.joinToString(" ")
}

/** The usual category for a well-known merchant or type of shop, or null when it isn't recognised. */
fun knownCategory(merchantKey: String): BuiltInCategory? {
    val padded = " $merchantKey "
    val words = merchantKey.split(' ')
    return byLength.firstOrNull { " ${it.first} " in padded }?.second
        // Payment addresses often join the brand to something else, as in "swiggyupi".
        ?: brandsByLength.firstOrNull { (brand, _) -> brand.length >= MIN_JOINED && words[0].startsWith(brand) }?.second
}

private const val MIN_JOINED = 6

/** Names distinctive enough to be recognised at the start of a longer word. */
private val brands = mapOf(
    BuiltInCategory.FOOD to
        "SWIGGY, ZOMATO, DOMINOS, PIZZA HUT, MCDONALDS, KFC, BURGER KING, STARBUCKS, SUBWAY, EATCLUB, " +
        "CHAAYOS, HALDIRAMS",
    BuiltInCategory.GROCERIES to
        "SWIGGY INSTAMART, INSTAMART, BLINKIT, ZEPTO, BIGBASKET, BIG BASKET, DMART, JIOMART, " +
        "RELIANCE FRESH, RELIANCE SMART, GROFERS, LICIOUS, COUNTRY DELIGHT, BBNOW, BBDAILY",
    BuiltInCategory.TRAVEL to
        "UBER, OLA, OLACABS, RAPIDO, IRCTC, REDBUS, MAKEMYTRIP, GOIBIBO, CLEARTRIP, IXIGO, INDIGO, " +
        "AIR INDIA, OYO, AIRBNB, FASTAG, INDIAN OIL, INDIANOIL, HPCL, BPCL, NAMMA YATRI, BMTC, ABHIBUS",
    BuiltInCategory.SHOPPING to
        "AMAZON, FLIPKART, MYNTRA, AJIO, MEESHO, SNAPDEAL, DECATHLON, IKEA, CROMA, LIFESTYLE, " +
        "WESTSIDE, ZUDIO, LENSKART, FIRSTCRY, RELIANCE DIGITAL, RELIANCE TRENDS, TATA CLIQ",
    BuiltInCategory.BILLS to "AIRTEL, JIO, VODAFONE, BSNL, ACT FIBERNET, TATA POWER, BESCOM, TANGEDCO, TNEB, MSEDCL, " +
        "TATA PLAY, HATHWAY, INDANE, BHARAT GAS, HP GAS, LIC",
    BuiltInCategory.HEALTH to "APOLLO, PHARMEASY, NETMEDS, TATA 1MG, 1MG, PRACTO, MEDPLUS, CULTFIT, CULT FIT",
    BuiltInCategory.EDUCATION to "UDEMY, COURSERA, UNACADEMY, BYJUS",
    BuiltInCategory.ENTERTAINMENT to
        "NETFLIX, SPOTIFY, HOTSTAR, JIOHOTSTAR, BOOKMYSHOW, SONYLIV, ZEE5, YOUTUBE, PVR, INOX, " +
        "PRIME VIDEO, AMAZON PRIME, AMAZON PRIME VIDEO, STEAM, PLAYSTATION, GAANA",
    BuiltInCategory.PERSONAL_CARE to "NYKAA, URBAN COMPANY, URBANCLAP, NATURALS, LAKME"
)

/** Ordinary words that say what kind of shop it is. These must match a whole word. */
private val shopWords = mapOf(
    BuiltInCategory.FOOD to
        "RESTAURANT, CAFE, BAKERY, BAKERS, SWEETS, TEA, COFFEE, CANTEEN, MESS, TIFFIN, TIFFINS, BIRYANI, " +
        "DHABA, JUICE, PIZZA, FOODS, EATERY, KITCHEN",
    BuiltInCategory.GROCERIES to
        "SUPERMARKET, SUPER MARKET, GROCERY, GROCERIES, KIRANA, PROVISION, PROVISIONS, DAIRY, MILK, " +
        "VEGETABLES, FRUITS, HYPERMARKET",
    BuiltInCategory.TRAVEL to
        "METRO, PETROL, PETROLEUM, FUEL, FUELS, FILLING STATION, SERVICE STATION, PARKING, TOLL, TAXI, " +
        "CABS, TRAVELS, RAILWAY, RAILWAYS, AIRLINES, BUS",
    BuiltInCategory.SHOPPING to "TEXTILES, GARMENTS, FASHION, FOOTWEAR, ELECTRONICS, MALL, SILKS, JEWELLERS",
    BuiltInCategory.BILLS to "ELECTRICITY, BROADBAND, RECHARGE, PREPAID, POSTPAID, GAS, WATER BOARD, DTH, INSURANCE",
    BuiltInCategory.RENT to "RENT, HOSTEL, PG",
    BuiltInCategory.HEALTH to
        "PHARMACY, MEDICAL, MEDICALS, MEDICINES, HOSPITAL, CLINIC, DIAGNOSTICS, DENTAL, GYM, FITNESS",
    BuiltInCategory.EDUCATION to
        "SCHOOL, COLLEGE, UNIVERSITY, TUITION, ACADEMY, BOOK SHOP, BOOKS, STATIONERY, STATIONERS",
    BuiltInCategory.ENTERTAINMENT to "CINEMA, CINEMAS, THEATRE, MULTIPLEX, GAMES",
    BuiltInCategory.PERSONAL_CARE to "SALON, SPA, PARLOUR, BEAUTY",
    BuiltInCategory.FEES to "SMS CHARGES, CHARGES, ANNUAL FEE, PENALTY, GST, LATE FEE"
)

private fun Map<BuiltInCategory, String>.longestFirst() =
    flatMap { (category, names) -> names.split(", ").map { it to category } }.sortedByDescending { it.first.length }

private val brandsByLength = brands.longestFirst()

/** Longest first, so "SWIGGY INSTAMART" is found before "SWIGGY". */
private val byLength = (brands.longestFirst() + shopWords.longestFirst()).sortedByDescending { it.first.length }
