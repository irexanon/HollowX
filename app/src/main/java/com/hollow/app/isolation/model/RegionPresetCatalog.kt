package com.hollow.app.isolation.model

import java.util.Locale

/**
 * Curated 1-tap multi-region presets pairing consistent carrier, MCC/MNC,
 * ISO country code, IANA timezone, BCP-47 locale, and city coordinates.
 */
data class RegionPreset(
    val id: String,
    val displayName: String,
    val city: String,
    val countryIso: String,
    val carrierName: String,
    val simOperatorNumeric: String,
    val timezoneId: String,
    val localeTag: String,
    val latitude: Double,
    val longitude: Double
)

object RegionPresetCatalog {

    const val DEFAULT_BLOCKED_COUNTRIES = "CN,RU,IR,KP,BY,CU,SY"

    val PRESETS: List<RegionPreset> = listOf(
        RegionPreset(
            id = "us_ny",
            displayName = "United States (NY)",
            city = "New York",
            countryIso = "us",
            carrierName = "T-Mobile",
            simOperatorNumeric = "310260",
            timezoneId = "America/New_York",
            localeTag = "en-US",
            latitude = 40.7128,
            longitude = -74.0060
        ),
        RegionPreset(
            id = "us_la",
            displayName = "United States (LA)",
            city = "Los Angeles",
            countryIso = "us",
            carrierName = "AT&T",
            simOperatorNumeric = "310410",
            timezoneId = "America/Los_Angeles",
            localeTag = "en-US",
            latitude = 34.0522,
            longitude = -118.2437
        ),
        RegionPreset(
            id = "gb_lon",
            displayName = "United Kingdom",
            city = "London",
            countryIso = "gb",
            carrierName = "EE",
            simOperatorNumeric = "23430",
            timezoneId = "Europe/London",
            localeTag = "en-GB",
            latitude = 51.5074,
            longitude = -0.1278
        ),
        RegionPreset(
            id = "de_fra",
            displayName = "Germany",
            city = "Frankfurt",
            countryIso = "de",
            carrierName = "Telekom.de",
            simOperatorNumeric = "26201",
            timezoneId = "Europe/Berlin",
            localeTag = "de-DE",
            latitude = 50.1109,
            longitude = 8.6821
        ),
        RegionPreset(
            id = "jp_tyo",
            displayName = "Japan",
            city = "Tokyo",
            countryIso = "jp",
            carrierName = "NTT DOCOMO",
            simOperatorNumeric = "44010",
            timezoneId = "Asia/Tokyo",
            localeTag = "ja-JP",
            latitude = 35.6762,
            longitude = 139.6503
        ),
        RegionPreset(
            id = "sg_sin",
            displayName = "Singapore",
            city = "Singapore",
            countryIso = "sg",
            carrierName = "Singtel",
            simOperatorNumeric = "52501",
            timezoneId = "Asia/Singapore",
            localeTag = "en-SG",
            latitude = 1.3521,
            longitude = 103.8198
        ),
        RegionPreset(
            id = "ca_tor",
            displayName = "Canada",
            city = "Toronto",
            countryIso = "ca",
            carrierName = "Rogers",
            simOperatorNumeric = "302720",
            timezoneId = "America/Toronto",
            localeTag = "en-CA",
            latitude = 43.6532,
            longitude = -79.3832
        ),
        RegionPreset(
            id = "au_syd",
            displayName = "Australia",
            city = "Sydney",
            countryIso = "au",
            carrierName = "Telstra",
            simOperatorNumeric = "50501",
            timezoneId = "Australia/Sydney",
            localeTag = "en-AU",
            latitude = -33.8688,
            longitude = 151.2093
        ),
        RegionPreset(
            id = "nl_ams",
            displayName = "Netherlands",
            city = "Amsterdam",
            countryIso = "nl",
            carrierName = "KPN",
            simOperatorNumeric = "20408",
            timezoneId = "Europe/Amsterdam",
            localeTag = "nl-NL",
            latitude = 52.3676,
            longitude = 4.9041
        ),
        RegionPreset(
            id = "fr_par",
            displayName = "France",
            city = "Paris",
            countryIso = "fr",
            carrierName = "Orange F",
            simOperatorNumeric = "20801",
            timezoneId = "Europe/Paris",
            localeTag = "fr-FR",
            latitude = 48.8566,
            longitude = 2.3522
        ),
        RegionPreset(
            id = "ch_zrh",
            displayName = "Switzerland",
            city = "Zurich",
            countryIso = "ch",
            carrierName = "Swisscom",
            simOperatorNumeric = "22801",
            timezoneId = "Europe/Zurich",
            localeTag = "de-CH",
            latitude = 47.3769,
            longitude = 8.5417
        ),
        RegionPreset(
            id = "kr_sel",
            displayName = "South Korea",
            city = "Seoul",
            countryIso = "kr",
            carrierName = "SKTelecom",
            simOperatorNumeric = "45005",
            timezoneId = "Asia/Seoul",
            localeTag = "ko-KR",
            latitude = 37.5665,
            longitude = 126.9780
        )
    )

    fun findById(id: String?): RegionPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

    fun findByCountryIso(iso: String?): RegionPreset? {
        if (iso.isNullOrBlank()) return null
        val norm = iso.trim().lowercase(Locale.US)
        return PRESETS.firstOrNull { it.countryIso == norm }
    }

    fun parseBlockedCountries(csv: String?): Set<String> {
        if (csv.isNullOrBlank()) return emptySet()
        return csv.split(',', ';', ' ')
            .asSequence()
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }
            .toSet()
    }

    fun isCountryBlocked(countryIso: String?, blockedCsv: String?): Boolean {
        if (countryIso.isNullOrBlank()) return false
        val code = countryIso.trim().uppercase(Locale.US)
        if (code.length != 2) return false
        return code in parseBlockedCountries(blockedCsv)
    }
}
