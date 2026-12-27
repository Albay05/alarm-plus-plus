package com.albay.alarm.data
data class CityPreset(
    val displayCity: String,
    val displayCountry: String,
    val apiCity: String,
    val apiCountry: String,
    val isTurkey: Boolean,
) {
    val displayLabel: String get() = "$displayCity, $displayCountry"
}

/** Türkçe karakter ve büyük/küçük harf farkı olmadan arama eşleştirmesi için. */
internal fun normalizeForSearch(text: String): String = buildString(text.length) {
    for (ch in text.trim()) {
        append(
            when (ch) {
                'Ç', 'ç' -> 'c'
                'Ğ', 'ğ' -> 'g'
                'İ', 'I', 'ı', 'i' -> 'i'
                'Ö', 'ö' -> 'o'
                'Ş', 'ş' -> 's'
                'Ü', 'ü' -> 'u'
                else -> ch.lowercaseChar()
            }
        )
    }
}

object CityPresets {
    private fun tr(display: String, api: String = display) = CityPreset(
        displayCity = display,
        displayCountry = "Türkiye",
        apiCity = api,
        apiCountry = "Turkey",
        isTurkey = true,
    )

    private fun world(displayCity: String, displayCountry: String, apiCity: String, apiCountry: String) =
        CityPreset(
            displayCity = displayCity,
            displayCountry = displayCountry,
            apiCity = apiCity,
            apiCountry = apiCountry,
            isTurkey = false,
        )

    val turkey: List<CityPreset> = listOf(
        tr("Adana"),
        tr("Adıyaman", "Adiyaman"),
        tr("Afyonkarahisar"),
        tr("Ağrı", "Agri"),
        tr("Aksaray"),
        tr("Amasya"),
        tr("Ankara"),
        tr("Antalya"),
        tr("Ardahan"),
        tr("Artvin"),
        tr("Aydın", "Aydin"),
        tr("Balıkesir", "Balikesir"),
        tr("Bartın", "Bartin"),
        tr("Batman"),
        tr("Bayburt"),
        tr("Bilecik"),
        tr("Bingöl", "Bingol"),
        tr("Bitlis"),
        tr("Bolu"),
        tr("Burdur"),
        tr("Bursa"),
        tr("Çanakkale", "Canakkale"),
        tr("Çankırı", "Cankiri"),
        tr("Çorum", "Corum"),
        tr("Denizli"),
        tr("Diyarbakır", "Diyarbakir"),
        tr("Düzce", "Duzce"),
        tr("Edirne"),
        tr("Elazığ", "Elazig"),
        tr("Erzincan"),
        tr("Erzurum"),
        tr("Eskişehir", "Eskisehir"),
        tr("Gaziantep"),
        tr("Giresun"),
        tr("Gümüşhane", "Gumushane"),
        tr("Hakkari"),
        tr("Hatay"),
        tr("Iğdır", "Igdir"),
        tr("Isparta"),
        tr("İstanbul", "Istanbul"),
        tr("İzmir", "Izmir"),
        tr("Kahramanmaraş", "Kahramanmaras"),
        tr("Karabük", "Karabuk"),
        tr("Karaman"),
        tr("Kars"),
        tr("Kastamonu"),
        tr("Kayseri"),
        tr("Kırıkkale", "Kirikkale"),
        tr("Kırklareli", "Kirklareli"),
        tr("Kırşehir", "Kirsehir"),
        tr("Kilis"),
        tr("Kocaeli"),
        tr("Konya"),
        tr("Kütahya", "Kutahya"),
        tr("Malatya"),
        tr("Manisa"),
        tr("Mardin"),
        tr("Mersin"),
        tr("Muğla", "Mugla"),
        tr("Muş", "Mus"),
        tr("Nevşehir", "Nevsehir"),
        tr("Niğde", "Nigde"),
        tr("Ordu"),
        tr("Osmaniye"),
        tr("Rize"),
        tr("Sakarya"),
        tr("Samsun"),
        tr("Siirt"),
        tr("Sinop"),
        tr("Sivas"),
        tr("Şanlıurfa", "Sanliurfa"),
        tr("Şırnak", "Sirnak"),
        tr("Tekirdağ", "Tekirdag"),
        tr("Tokat"),
        tr("Trabzon"),
        tr("Tunceli"),
        tr("Uşak", "Usak"),
        tr("Van"),
        tr("Yalova"),
        tr("Yozgat"),
        tr("Zonguldak"),
    )

    val worldCities: List<CityPreset> = listOf(
        world("Mekke", "Suudi Arabistan", "Makkah", "Saudi Arabia"),
        world("Medine", "Suudi Arabistan", "Madinah", "Saudi Arabia"),
        world("Riyad", "Suudi Arabistan", "Riyadh", "Saudi Arabia"),
        world("Cidde", "Suudi Arabistan", "Jeddah", "Saudi Arabia"),
        world("Kudüs", "Filistin", "Jerusalem", "Palestine"),
        world("Kahire", "Mısır", "Cairo", "Egypt"),
        world("Dubai", "BAE", "Dubai", "United Arab Emirates"),
        world("Doha", "Katar", "Doha", "Qatar"),
        world("Bakü", "Azerbaycan", "Baku", "Azerbaijan"),
        world("Saraybosna", "Bosna Hersek", "Sarajevo", "Bosnia and Herzegovina"),
        world("Lefkoşa", "KKTC", "Nicosia", "Cyprus"),
        world("Berlin", "Almanya", "Berlin", "Germany"),
        world("Münih", "Almanya", "Munich", "Germany"),
        world("Köln", "Almanya", "Cologne", "Germany"),
        world("Frankfurt", "Almanya", "Frankfurt", "Germany"),
        world("Hamburg", "Almanya", "Hamburg", "Germany"),
        world("Amsterdam", "Hollanda", "Amsterdam", "Netherlands"),
        world("Brüksel", "Belçika", "Brussels", "Belgium"),
        world("Paris", "Fransa", "Paris", "France"),
        world("Londra", "İngiltere", "London", "United Kingdom"),
        world("Viyana", "Avusturya", "Vienna", "Austria"),
        world("Zürih", "İsviçre", "Zurich", "Switzerland"),
        world("Stokholm", "İsveç", "Stockholm", "Sweden"),
        world("New York", "ABD", "New York", "United States"),
        world("Chicago", "ABD", "Chicago", "United States"),
        world("Toronto", "Kanada", "Toronto", "Canada"),
        world("Kuala Lumpur", "Malezya", "Kuala Lumpur", "Malaysia"),
        world("Cakarta", "Endonezya", "Jakarta", "Indonesia"),
        world("Tokyo", "Japonya", "Tokyo", "Japan"),
        world("Sidney", "Avustralya", "Sydney", "Australia"),
    )

    val all: List<CityPreset> = turkey + worldCities

    fun search(query: String): List<CityPreset> {
        val q = normalizeForSearch(query)
        if (q.isEmpty()) return all
        return all.filter { preset ->
            normalizeForSearch(preset.displayCity).contains(q) ||
                    normalizeForSearch(preset.displayCountry).contains(q) ||
                    normalizeForSearch(preset.apiCity).contains(q) ||
                    normalizeForSearch(preset.apiCountry).contains(q)
        }
    }
}
