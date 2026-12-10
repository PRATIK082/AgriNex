package com.agrinex.soil.core.protocol

import kotlinx.serialization.json.Json

/**
 * One JSON configuration for every protocol payload.
 *
 * Unknown keys are tolerated because the contract allows additive optional
 * fields. Missing required fields still fail decoding. Nulls are encoded
 * explicitly so a "missing" value is never silently omitted from stored JSON.
 */
val ProtocolJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = true
    encodeDefaults = true
    isLenient = false
    allowSpecialFloatingPointValues = false
    prettyPrint = false
}
