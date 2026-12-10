package com.agrinex.soil.util

import androidx.annotation.StringRes
import com.agrinex.soil.R
import com.agrinex.soil.core.protocol.DomainStatus
import com.agrinex.soil.core.protocol.EvidenceClass
import com.agrinex.soil.core.protocol.ChannelValidity
import com.agrinex.soil.core.protocol.ParameterCategory
import java.util.Locale

enum class CategorySection { CHEMICAL, PHYSICAL, BIOLOGICAL, OTHER }

@StringRes
fun evidenceRes(value: EvidenceClass?): Int = when (value) {
    EvidenceClass.MEASURED -> R.string.evidence_measured
    EvidenceClass.ESTIMATED -> R.string.evidence_estimated
    EvidenceClass.LAB -> R.string.evidence_lab
    EvidenceClass.DERIVED -> R.string.evidence_derived
    EvidenceClass.NOT_MEASURED, null -> R.string.evidence_not_measured
}

@StringRes
fun domainRes(value: DomainStatus?): Int = when (value) {
    DomainStatus.IN_DOMAIN -> R.string.model_domain_in
    DomainStatus.OUT_OF_DOMAIN -> R.string.model_domain_out
    DomainStatus.UNKNOWN, null -> R.string.model_domain_unknown
}

@StringRes
fun validityRes(value: ChannelValidity?): Int = when (value) {
    ChannelValidity.VALID -> R.string.validity_valid
    ChannelValidity.INVALID -> R.string.validity_invalid
    ChannelValidity.SATURATED -> R.string.validity_saturated
    ChannelValidity.LOW_SIGNAL -> R.string.validity_low_signal
    ChannelValidity.OUT_OF_RANGE -> R.string.validity_out_of_range
    ChannelValidity.REFERENCE_INVALID -> R.string.validity_reference_invalid
    null -> R.string.common_unknown
}

@StringRes
fun preparationRes(code: String?): Int = when (code) {
    "air_dried" -> R.string.prep_air_dried
    "oven_dried" -> R.string.prep_oven_dried
    "fresh" -> R.string.prep_fresh
    "ground" -> R.string.prep_ground
    "sieved" -> R.string.prep_sieved
    else -> R.string.common_unknown
}

@StringRes
fun moistureRes(code: String?): Int = when (code) {
    "air_dry" -> R.string.moisture_air_dry
    "fresh" -> R.string.moisture_fresh
    "oven_dry" -> R.string.moisture_oven_dry
    else -> R.string.common_unknown
}

@StringRes
fun categorySectionRes(section: CategorySection): Int = when (section) {
    CategorySection.CHEMICAL -> R.string.analysis_category_chemical
    CategorySection.PHYSICAL -> R.string.analysis_category_physical
    CategorySection.BIOLOGICAL -> R.string.analysis_category_biological
    CategorySection.OTHER -> R.string.analysis_category_other
}

fun sectionFor(category: ParameterCategory): CategorySection = when (category) {
    ParameterCategory.CHEMICAL_MACRO,
    ParameterCategory.CHEMICAL_MICRO,
    ParameterCategory.CHEMICAL_OTHER,
    ParameterCategory.CONTAMINANT,
    -> CategorySection.CHEMICAL

    ParameterCategory.PHYSICAL,
    ParameterCategory.HYDROLOGICAL,
    -> CategorySection.PHYSICAL

    ParameterCategory.BIOLOGICAL -> CategorySection.BIOLOGICAL
    ParameterCategory.SAMPLE,
    ParameterCategory.INSTRUMENT,
    ParameterCategory.WATER,
    ParameterCategory.INTERPRETATION,
    -> CategorySection.OTHER
}

fun formatNumber(value: Double, decimals: Int = 3): String {
    if (!value.isFinite()) return "—"
    val text = String.format(Locale.ROOT, "%.${decimals}f", value)
    if (!text.contains('.')) return text
    return text.trimEnd('0').trimEnd('.')
}

fun formatCount(value: Double): String = String.format(Locale.ROOT, "%.0f", value)

fun formatUptime(ms: Long?): String {
    if (ms == null || ms < 0) return "—"
    val totalSeconds = ms / 1000
    val days = totalSeconds / 86_400
    val hours = (totalSeconds % 86_400) / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return buildString {
        if (days > 0) append("${days}d ")
        append(String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds))
    }.trim()
}

fun formatTemperature(value: Double): String = "${formatNumber(value, 1)} °C"

fun displayDate(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    return iso.take(10)
}

fun displayDateTime(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    return iso.replace('T', ' ').removeSuffix("Z").take(19) + " UTC"
}
