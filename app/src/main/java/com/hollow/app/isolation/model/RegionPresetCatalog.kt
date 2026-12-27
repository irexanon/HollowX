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
        RegionPreset("us_ny", "United States (NY)", "New York", "us", "T-Mobile", "310260", "America/New_York", "en-US", 40.7128, -74.0060),
        RegionPreset("us_la", "United States (LA)", "Los Angeles", "us", "AT&T", "310410", "America/Los_Angeles", "en-US", 34.0522, -118.2437),
        RegionPreset("us_chi", "United States (IL)", "Chicago", "us", "Verizon", "311480", "America/Chicago", "en-US", 41.8781, -87.6298),
        RegionPreset("gb_lon", "United Kingdom", "London", "gb", "EE", "23430", "Europe/London", "en-GB", 51.5074, -0.1278),
        RegionPreset("de_fra", "Germany", "Frankfurt", "de", "Telekom.de", "26201", "Europe/Berlin", "de-DE", 50.1109, 8.6821),
        RegionPreset("jp_tyo", "Japan", "Tokyo", "jp", "NTT DOCOMO", "44010", "Asia/Tokyo", "ja-JP", 35.6762, 139.6503),
        RegionPreset("sg_sin", "Singapore", "Singapore", "sg", "Singtel", "52501", "Asia/Singapore", "en-SG", 1.3521, 103.8198),
        RegionPreset("ca_tor", "Canada", "Toronto", "ca", "Rogers", "302720", "America/Toronto", "en-CA", 43.6532, -79.3832),
        RegionPreset("au_syd", "Australia", "Sydney", "au", "Telstra", "50501", "Australia/Sydney", "en-AU", -33.8688, 151.2093),
        RegionPreset("nl_ams", "Netherlands", "Amsterdam", "nl", "KPN", "20408", "Europe/Amsterdam", "nl-NL", 52.3676, 4.9041),
        RegionPreset("fr_par", "France", "Paris", "fr", "Orange F", "20801", "Europe/Paris", "fr-FR", 48.8566, 2.3522),
        RegionPreset("ch_zur", "Switzerland", "Zurich", "ch", "Swisscom", "22801", "Europe/Zurich", "de-CH", 47.3769, 8.5417),
        RegionPreset("kr_sel", "South Korea", "Seoul", "kr", "SK Telecom", "45005", "Asia/Seoul", "ko-KR", 37.5665, 126.9780),
        RegionPreset("se_sto", "Sweden", "Stockholm", "se", "Telia S", "24001", "Europe/Stockholm", "sv-SE", 59.3293, 18.0686),
        RegionPreset("no_osl", "Norway", "Oslo", "no", "Telenor", "24201", "Europe/Oslo", "nb-NO", 59.9139, 10.7522),
        RegionPreset("fi_hel", "Finland", "Helsinki", "fi", "Elisa", "24405", "Europe/Helsinki", "fi-FI", 60.1699, 24.9384),
        RegionPreset("ie_dub", "Ireland", "Dublin", "ie", "Vodafone IE", "27201", "Europe/Dublin", "en-IE", 53.3498, -6.2603),
        RegionPreset("es_mad", "Spain", "Madrid", "es", "Movistar", "21407", "Europe/Madrid", "es-ES", 40.4168, -3.7038),
        RegionPreset("it_mil", "Italy", "Milan", "it", "TIM", "22201", "Europe/Rome", "it-IT", 45.4642, 9.1900),
        RegionPreset("pl_waw", "Poland", "Warsaw", "pl", "Orange PL", "26003", "Europe/Warsaw", "pl-PL", 52.2297, 21.0122),
        RegionPreset("at_vie", "Austria", "Vienna", "at", "A1", "23201", "Europe/Vienna", "de-AT", 48.2082, 16.3738),
        RegionPreset("br_sao", "Brazil", "Sao Paulo", "br", "Vivo", "72406", "America/Sao_Paulo", "pt-BR", -23.5505, -46.6333),
        RegionPreset("mx_cdm", "Mexico", "Mexico City", "mx", "Telcel", "334020", "America/Mexico_City", "es-MX", 19.4326, -99.1332),
        RegionPreset("in_mum", "India", "Mumbai", "in", "Jio 5G", "405874", "Asia/Kolkata", "en-IN", 19.0760, 72.8777),
        RegionPreset("ae_dxb", "UAE", "Dubai", "ae", "Etisalat", "42402", "Asia/Dubai", "en-AE", 25.2048, 55.2708),
        RegionPreset("tr_ist", "Turkey", "Istanbul", "tr", "Turkcell", "28601", "Europe/Istanbul", "tr-TR", 41.0082, 28.9784),
        RegionPreset("tw_tpe", "Taiwan", "Taipei", "tw", "Chunghwa", "46692", "Asia/Taipei", "zh-TW", 25.0330, 121.5654),
        RegionPreset("hk_hkg", "Hong Kong", "Hong Kong", "hk", "CSL", "45400", "Asia/Hong_Kong", "zh-HK", 22.3193, 114.1694),
        RegionPreset("my_kul", "Malaysia", "Kuala Lumpur", "my", "Maxis", "50212", "Asia/Kuala_Lumpur", "ms-MY", 3.1390, 101.6869),
        RegionPreset("th_bkk", "Thailand", "Bangkok", "th", "AIS", "52003", "Asia/Bangkok", "th-TH", 13.7563, 100.5018),
        RegionPreset("id_jkt", "Indonesia", "Jakarta", "id", "Telkomsel", "51010", "Asia/Jakarta", "id-ID", -6.2088, 106.8456),
        RegionPreset("nz_akl", "New Zealand", "Auckland", "nz", "Spark NZ", "53005", "Pacific/Auckland", "en-NZ", -36.8485, 174.7633)
    )

    fun findById(id: String?): RegionPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

    fun findByCountryIso(iso: String?): RegionPreset? {
        if (iso.isNullOrBlank()) return null
        val clean = iso.trim().lowercase(Locale.US)
        return PRESETS.firstOrNull { it.countryIso.equals(clean, ignoreCase = true) }
    }

    fun search(query: String): List<RegionPreset> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return PRESETS
        return PRESETS.filter { p ->
            p.displayName.lowercase(Locale.US).contains(q) ||
                p.city.lowercase(Locale.US).contains(q) ||
                p.countryIso.lowercase(Locale.US).contains(q) ||
                p.carrierName.lowercase(Locale.US).contains(q) ||
                p.timezoneId.lowercase(Locale.US).contains(q)
        }
    }

    fun parseBlockedCountries(csv: String?): Set<String> {
        if (csv.isNullOrBlank()) return emptySet()
        return csv.split(',', ';', ' ')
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
