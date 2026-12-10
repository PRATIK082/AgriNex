package com.agrinex.soil.core.data.db

import androidx.room.TypeConverter
import com.agrinex.soil.core.protocol.ChannelValidity
import com.agrinex.soil.core.protocol.DomainStatus
import com.agrinex.soil.core.protocol.EvidenceClass
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.core.protocol.ParameterCategory
import com.agrinex.soil.core.protocol.ParameterState
import com.agrinex.soil.core.protocol.ScanMode
import com.agrinex.soil.core.protocol.ScanState

/**
 * Enums are persisted using their wire spelling, never ordinal. That keeps Room
 * rows readable against the JSON contract and safe across enum reordering.
 */
class Converters {
    @TypeConverter fun illuminationToString(value: Illumination?): String? = value?.wire
    @TypeConverter fun stringToIllumination(value: String?): Illumination? = value?.let {
        Illumination.entries.firstOrNull { entry -> entry.wire == it }
            ?: throw IllegalArgumentException("Unknown illumination '$it'")
    }

    @TypeConverter fun scanModeToString(value: ScanMode?): String? = value?.wire
    @TypeConverter fun stringToScanMode(value: String?): ScanMode? = value?.let {
        when (it) {
            "dark" -> ScanMode.DARK
            "white" -> ScanMode.WHITE
            "sample" -> ScanMode.SAMPLE
            else -> throw IllegalArgumentException("Unknown scan mode '$it'")
        }
    }

    @TypeConverter fun scanStateToString(value: ScanState?): String? = value?.wire
    @TypeConverter fun stringToScanState(value: String?): ScanState? = value?.let {
        when (it) {
            "idle" -> ScanState.IDLE
            "dark" -> ScanState.DARK
            "white" -> ScanState.WHITE
            "sample" -> ScanState.SAMPLE
            "qc" -> ScanState.QC
            "complete" -> ScanState.COMPLETE
            "aborted" -> ScanState.ABORTED
            "error" -> ScanState.ERROR
            else -> throw IllegalArgumentException("Unknown scan state '$it'")
        }
    }

    @TypeConverter fun validityToString(value: ChannelValidity?): String? = value?.wire
    @TypeConverter fun stringToValidity(value: String?): ChannelValidity? = value?.let {
        when (it) {
            "valid" -> ChannelValidity.VALID
            "invalid" -> ChannelValidity.INVALID
            "saturated" -> ChannelValidity.SATURATED
            "low_signal" -> ChannelValidity.LOW_SIGNAL
            "out_of_range" -> ChannelValidity.OUT_OF_RANGE
            "reference_invalid" -> ChannelValidity.REFERENCE_INVALID
            else -> throw IllegalArgumentException("Unknown channel validity '$it'")
        }
    }

    @TypeConverter fun evidenceToString(value: EvidenceClass?): String? = value?.wire
    @TypeConverter fun stringToEvidence(value: String?): EvidenceClass? = value?.let {
        when (it) {
            "measured" -> EvidenceClass.MEASURED
            "estimated" -> EvidenceClass.ESTIMATED
            "lab" -> EvidenceClass.LAB
            "derived" -> EvidenceClass.DERIVED
            "not_measured" -> EvidenceClass.NOT_MEASURED
            else -> throw IllegalArgumentException("Unknown evidence class '$it'")
        }
    }

    @TypeConverter fun stateToString(value: ParameterState?): String? = value?.wire
    @TypeConverter fun stringToState(value: String?): ParameterState? = value?.let {
        when (it) {
            "measured" -> ParameterState.MEASURED
            "estimated" -> ParameterState.ESTIMATED
            "lab" -> ParameterState.LAB
            "derived" -> ParameterState.DERIVED
            "not_measured" -> ParameterState.NOT_MEASURED
            else -> throw IllegalArgumentException("Unknown parameter state '$it'")
        }
    }

    @TypeConverter fun categoryToString(value: ParameterCategory?): String? = value?.wire
    @TypeConverter fun stringToCategory(value: String?): ParameterCategory? = value?.let {
        when (it) {
            "sample" -> ParameterCategory.SAMPLE
            "instrument" -> ParameterCategory.INSTRUMENT
            "chemical_macro" -> ParameterCategory.CHEMICAL_MACRO
            "chemical_micro" -> ParameterCategory.CHEMICAL_MICRO
            "chemical_other" -> ParameterCategory.CHEMICAL_OTHER
            "physical" -> ParameterCategory.PHYSICAL
            "hydrological" -> ParameterCategory.HYDROLOGICAL
            "biological" -> ParameterCategory.BIOLOGICAL
            "water" -> ParameterCategory.WATER
            "contaminant" -> ParameterCategory.CONTAMINANT
            "interpretation" -> ParameterCategory.INTERPRETATION
            else -> throw IllegalArgumentException("Unknown parameter category '$it'")
        }
    }

    @TypeConverter fun domainToString(value: DomainStatus?): String? = value?.wire
    @TypeConverter fun stringToDomain(value: String?): DomainStatus? = value?.let {
        when (it) {
            "in_domain" -> DomainStatus.IN_DOMAIN
            "out_of_domain" -> DomainStatus.OUT_OF_DOMAIN
            "unknown" -> DomainStatus.UNKNOWN
            else -> throw IllegalArgumentException("Unknown domain status '$it'")
        }
    }
}

internal val ScanMode.wire: String
    get() = when (this) {
        ScanMode.DARK -> "dark"
        ScanMode.WHITE -> "white"
        ScanMode.SAMPLE -> "sample"
    }

internal val ScanState.wire: String
    get() = when (this) {
        ScanState.IDLE -> "idle"
        ScanState.DARK -> "dark"
        ScanState.WHITE -> "white"
        ScanState.SAMPLE -> "sample"
        ScanState.QC -> "qc"
        ScanState.COMPLETE -> "complete"
        ScanState.ABORTED -> "aborted"
        ScanState.ERROR -> "error"
    }

internal val ChannelValidity.wire: String
    get() = when (this) {
        ChannelValidity.VALID -> "valid"
        ChannelValidity.INVALID -> "invalid"
        ChannelValidity.SATURATED -> "saturated"
        ChannelValidity.LOW_SIGNAL -> "low_signal"
        ChannelValidity.OUT_OF_RANGE -> "out_of_range"
        ChannelValidity.REFERENCE_INVALID -> "reference_invalid"
    }

internal val EvidenceClass.wire: String
    get() = when (this) {
        EvidenceClass.MEASURED -> "measured"
        EvidenceClass.ESTIMATED -> "estimated"
        EvidenceClass.LAB -> "lab"
        EvidenceClass.DERIVED -> "derived"
        EvidenceClass.NOT_MEASURED -> "not_measured"
    }

internal val ParameterState.wire: String
    get() = when (this) {
        ParameterState.MEASURED -> "measured"
        ParameterState.ESTIMATED -> "estimated"
        ParameterState.LAB -> "lab"
        ParameterState.DERIVED -> "derived"
        ParameterState.NOT_MEASURED -> "not_measured"
    }

internal val ParameterCategory.wire: String
    get() = when (this) {
        ParameterCategory.SAMPLE -> "sample"
        ParameterCategory.INSTRUMENT -> "instrument"
        ParameterCategory.CHEMICAL_MACRO -> "chemical_macro"
        ParameterCategory.CHEMICAL_MICRO -> "chemical_micro"
        ParameterCategory.CHEMICAL_OTHER -> "chemical_other"
        ParameterCategory.PHYSICAL -> "physical"
        ParameterCategory.HYDROLOGICAL -> "hydrological"
        ParameterCategory.BIOLOGICAL -> "biological"
        ParameterCategory.WATER -> "water"
        ParameterCategory.CONTAMINANT -> "contaminant"
        ParameterCategory.INTERPRETATION -> "interpretation"
    }

internal val DomainStatus.wire: String
    get() = when (this) {
        DomainStatus.IN_DOMAIN -> "in_domain"
        DomainStatus.OUT_OF_DOMAIN -> "out_of_domain"
        DomainStatus.UNKNOWN -> "unknown"
    }
