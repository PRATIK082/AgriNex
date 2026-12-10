package com.agrinex.soil.core.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParameterCatalogueTest {
    @Test
    fun catalogueHasUniqueIds() {
        val ids = ParameterCatalogue.parameters.map { it.parameterId }
        assertTrue(ids.isNotEmpty())
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun everyParameterCarriesARealLaboratoryMethodAndLimitation() {
        ParameterCatalogue.parameters.forEach { definition ->
            assertTrue(definition.parameterId.isNotBlank())
            assertTrue(definition.displayName.isNotBlank())
            assertTrue(definition.requiredMethod.isNotBlank())
            assertTrue(definition.defaultLimitation.isNotBlank())
        }
    }

    @Test
    fun lookupReturnsOnlyKnownParameters() {
        assertEquals(
            "soil_organic_carbon",
            ParameterCatalogue.find("soil_organic_carbon")?.parameterId,
        )
        assertEquals(null, ParameterCatalogue.find("does_not_exist"))
    }
}
