package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.ParameterCategory

data class ParameterDefinition(
    val parameterId: String,
    val displayName: String,
    val category: ParameterCategory,
    val unit: String?,
    val basis: String?,
    val requiredMethod: String,
    val defaultLimitation: String,
)

/**
 * Minimum honest catalogue. Parameters without a validated 18-band model are
 * always reported as not_measured together with the laboratory method that
 * would actually measure them.
 */
object ParameterCatalogue {
    val parameters: List<ParameterDefinition> = listOf(
        ParameterDefinition(
            parameterId = "soil_organic_carbon",
            displayName = "Soil organic carbon",
            category = ParameterCategory.CHEMICAL_OTHER,
            unit = "%",
            basis = "dry_weight",
            requiredMethod = "Wet oxidation (Walkley–Black) or dry combustion (ISO 10694)",
            defaultLimitation = "Vis–NIR estimates require site-specific validation and are not a laboratory determination.",
        ),
        ParameterDefinition(
            parameterId = "total_nitrogen",
            displayName = "Total nitrogen",
            category = ParameterCategory.CHEMICAL_MACRO,
            unit = "%",
            basis = "dry_weight",
            requiredMethod = "Kjeldahl digestion or dry combustion (ISO 13878)",
            defaultLimitation = "Total N is not measured by this 18-band device.",
        ),
        ParameterDefinition(
            parameterId = "available_phosphorus",
            displayName = "Available phosphorus",
            category = ParameterCategory.CHEMICAL_MACRO,
            unit = "mg/kg",
            basis = "dry_weight",
            requiredMethod = "Olsen-P (0.5 M NaHCO3, pH 8.5) or Bray-1 extraction",
            defaultLimitation = "Available P requires a chemical extraction; no spectral estimate is produced.",
        ),
        ParameterDefinition(
            parameterId = "available_potassium",
            displayName = "Available potassium",
            category = ParameterCategory.CHEMICAL_MACRO,
            unit = "mg/kg",
            basis = "dry_weight",
            requiredMethod = "1 M ammonium acetate extraction with flame photometry or ICP-OES",
            defaultLimitation = "Exchangeable K requires chemical extraction; no spectral estimate is produced.",
        ),
        ParameterDefinition(
            parameterId = "available_sulphur",
            displayName = "Available sulphur",
            category = ParameterCategory.CHEMICAL_MACRO,
            unit = "mg/kg",
            basis = "dry_weight",
            requiredMethod = "0.15% CaCl2 extraction with ICP-OES or turbidimetry",
            defaultLimitation = "Available S requires chemical extraction; no spectral estimate is produced.",
        ),
        ParameterDefinition(
            parameterId = "soil_ph",
            displayName = "Soil pH",
            category = ParameterCategory.CHEMICAL_OTHER,
            unit = "pH",
            basis = "1:2.5_soil_water",
            requiredMethod = "Calibrated pH meter in a 1:2.5 soil:water suspension",
            defaultLimitation = "pH is not measured optically; a laboratory or field pH meter is required.",
        ),
        ParameterDefinition(
            parameterId = "electrical_conductivity",
            displayName = "Electrical conductivity",
            category = ParameterCategory.CHEMICAL_OTHER,
            unit = "dS/m",
            basis = "1:5_soil_water",
            requiredMethod = "EC meter in a 1:5 soil:water extract",
            defaultLimitation = "Salinity requires a conductivity measurement, not a spectral estimate.",
        ),
        ParameterDefinition(
            parameterId = "cation_exchange_capacity",
            displayName = "Cation exchange capacity",
            category = ParameterCategory.CHEMICAL_OTHER,
            unit = "cmol(+)/kg",
            basis = "dry_weight",
            requiredMethod = "1 M ammonium acetate saturation with distillation or ICP-OES",
            defaultLimitation = "CEC requires an exchange method; no 18-band estimate is claimed.",
        ),
        ParameterDefinition(
            parameterId = "soil_texture",
            displayName = "Particle-size distribution",
            category = ParameterCategory.PHYSICAL,
            unit = "%",
            basis = "mineral_fraction",
            requiredMethod = "Hydrometer or pipette method (ISO 11277)",
            defaultLimitation = "Texture requires physical dispersion and sedimentation or laser diffraction.",
        ),
        ParameterDefinition(
            parameterId = "bulk_density",
            displayName = "Bulk density",
            category = ParameterCategory.PHYSICAL,
            unit = "g/cm3",
            basis = "oven_dry",
            requiredMethod = "Undisturbed core sampling and oven drying (ISO 11272)",
            defaultLimitation = "Bulk density cannot be inferred from surface reflectance.",
        ),
        ParameterDefinition(
            parameterId = "soil_moisture",
            displayName = "Gravimetric soil moisture",
            category = ParameterCategory.HYDROLOGICAL,
            unit = "%",
            basis = "dry_weight",
            requiredMethod = "Oven drying at 105 °C (ISO 11465)",
            defaultLimitation = "Reported scan conditions are not a gravimetric moisture measurement.",
        ),
        ParameterDefinition(
            parameterId = "water_holding_capacity",
            displayName = "Water holding capacity",
            category = ParameterCategory.HYDROLOGICAL,
            unit = "%",
            basis = "dry_weight",
            requiredMethod = "Pressure plate at −33 kPa (field capacity)",
            defaultLimitation = "Water retention requires a pressure-plate measurement.",
        ),
        ParameterDefinition(
            parameterId = "microbial_biomass_carbon",
            displayName = "Microbial biomass carbon",
            category = ParameterCategory.BIOLOGICAL,
            unit = "mg/kg",
            basis = "dry_weight",
            requiredMethod = "Chloroform fumigation–extraction with dichromate or TOC analysis",
            defaultLimitation = "Biological properties are outside the scope of an 18-band Vis–NIR scan.",
        ),
        ParameterDefinition(
            parameterId = "heavy_metals",
            displayName = "Heavy metals (screening)",
            category = ParameterCategory.CONTAMINANT,
            unit = "mg/kg",
            basis = "dry_weight",
            requiredMethod = "Aqua regia digestion with ICP-MS (ISO 17294)",
            defaultLimitation = "Heavy metals are not quantified by this device; laboratory digestion is mandatory.",
        ),
        ParameterDefinition(
            parameterId = "soil_temperature",
            displayName = "Soil temperature at sampling",
            category = ParameterCategory.PHYSICAL,
            unit = "°C",
            basis = "in_situ",
            requiredMethod = "Calibrated thermometer at the sampling depth",
            defaultLimitation = "The sensor temperature is instrument temperature, not soil temperature.",
        ),
        ParameterDefinition(
            parameterId = "active_carbonate",
            displayName = "Active carbonate",
            category = ParameterCategory.CHEMICAL_OTHER,
            unit = "%",
            basis = "dry_weight",
            requiredMethod = "Scheibler calcimeter method",
            defaultLimitation = "Carbonate requires acid digestion and gas measurement.",
        ),
        ParameterDefinition(
            parameterId = "soil_colour",
            displayName = "Soil colour",
            category = ParameterCategory.INTERPRETATION,
            unit = null,
            basis = null,
            requiredMethod = "Munsell soil colour chart on a moist, crushed sample",
            defaultLimitation = "Munsell colour is an interpretation, not a spectral parameter.",
        ),
    )

    private val byId = parameters.associateBy { it.parameterId }

    fun find(parameterId: String): ParameterDefinition? = byId[parameterId]
}
