package ru.shapovalov.bedlam.feature.session.ui

import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import java.util.Locale

/** "City, Region, Country" without blanks or repeated parts (e.g. city-states). */
internal fun SessionInfo.locationLine(): String? =
    listOf(city, region, country)
        .mapNotNull { part -> part?.trim()?.takeIf { it.isNotEmpty() } }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .joinToString(", ")
        .takeIf { it.isNotEmpty() }

/** "AS64500 · Example Networks", or whichever half is known. */
internal fun SessionInfo.networkLine(): String? {
    val asnPart = asn?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        if (raw.all(Char::isDigit)) "AS$raw" else raw
    }
    val orgPart = asOrganization?.trim()?.takeIf { it.isNotEmpty() }
    return listOfNotNull(asnPart, orgPart).joinToString(" · ").takeIf { it.isNotEmpty() }
}

/** "52.3676, 4.9041" with a locale-independent decimal point so it pastes into maps. */
internal fun SessionInfo.coordinatesLine(): String? {
    val lat = latitude ?: return null
    val lon = longitude ?: return null
    return String.format(Locale.ROOT, "%.4f, %.4f", lat, lon)
}
