package com.example.weather_app.data.remote

import com.example.weather_app.model.CityRef
import java.text.Normalizer
import java.util.Locale

/** GeoNames city IDs and coordinates for prefecture seats in mainland provincial regions. */
internal object ChinaCityDirectory {
    private data class Entry(val city: CityRef, val names: Set<String>)
    private data class Province(
        val shortName: String,
        val names: Set<String>,
        val cities: List<Entry>,
    )

    data class Search(
        val province: String,
        val place: String,
        val cities: List<CityRef>,
        val exactCityElsewhere: Boolean,
        private val aliases: Set<String>,
    ) {
        fun contains(admin1: String, countryCode: String?): Boolean =
            countryCode == "CN" && normalize(admin1) in aliases
    }

    private val provinces: List<Province> by lazy {
        val resource = checkNotNull(javaClass.getResourceAsStream("/china-prefectures.tsv"))
        resource.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith('#') }
                .map { it.split('\t') }
                .groupBy { it[0] }
                .values.map { rows ->
                    val first = rows.first()
                    val shortName = first[2]
                    val aliases = names(first[1], shortName, first[3])
                    val entries = rows.map { row ->
                        val city = CityRef(
                            provider = OpenMeteoGateway.PROVIDER,
                            providerCityId = row[4],
                            name = row[5],
                            adminArea = shortName.takeUnless { it == row[5].removeSuffix("市") },
                            countryCode = "CN",
                            latitude = row[7].toDouble(),
                            longitude = row[8].toDouble(),
                            timezone = "Asia/Shanghai",
                        )
                        Entry(city, names(city.name, city.name.removeSuffix("市"), row[6]))
                    }
                    Province(shortName, aliases, entries)
                }
        }
    }

    private val provinceByAlias by lazy {
        provinces.flatMap { province -> province.names.map { it to province } }.toMap()
    }

    private val chinesePrefixes by lazy {
        provinceByAlias.keys.filter { it.all { char -> Character.UnicodeScript.of(char.code) == Character.UnicodeScript.HAN } }
            .sortedByDescending { it.length }
    }

    fun parse(query: String): Search? {
        val input = Normalizer.normalize(query, Normalizer.Form.NFKC).trim()
        val compact = normalize(input)
        provinceByAlias[compact]?.let { return result(it, "") }

        val parts = input.split(',', limit = 2).map { it.trim() }
        if (parts.size == 2) {
            provinceByAlias[normalize(parts[0])]?.let { return result(it, parts[1]) }
            provinceByAlias[normalize(parts[1])]?.let { return result(it, parts[0]) }
            return null
        }

        for (prefix in chinesePrefixes) {
            if (!compact.startsWith(prefix) || compact.length == prefix.length) continue
            val place = compact.removePrefix(prefix)
            val province = provinceByAlias.getValue(prefix)
            val explicitlyQualified = prefix != normalize(province.shortName)
            if (explicitlyQualified || provinces.any { it.hasExactCity(place) }) {
                return result(province, place, rejectCrossProvinceCity = true)
            }
        }
        return null
    }

    private fun result(province: Province, place: String, rejectCrossProvinceCity: Boolean = false): Search {
        val key = normalize(place)
        val matches = when {
            key.isEmpty() -> province.cities
            province.hasExactCity(key) -> province.cities.filter { key in it.names }
            else -> province.cities.filter { entry -> entry.names.any { it.startsWith(key) } }
        }
        return Search(
            province = province.shortName,
            place = place,
            cities = matches.map { it.city },
            exactCityElsewhere = rejectCrossProvinceCity && key.isNotEmpty() && matches.isEmpty() &&
                provinces.any { it != province && it.hasExactCity(key) },
            aliases = province.names,
        )
    }

    private fun Province.hasExactCity(name: String): Boolean = cities.any { name in it.names }

    private fun names(vararg values: String) =
        values.flatMap { it.split('|') }.map(::normalize).filter { it.isNotEmpty() }.toSet()

    private fun normalize(value: String) =
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .filterNot { it.isWhitespace() || it == '·' }
}
