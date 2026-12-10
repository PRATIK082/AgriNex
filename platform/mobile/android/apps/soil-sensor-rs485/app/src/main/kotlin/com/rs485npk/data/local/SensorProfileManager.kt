package com.rs485npk.data.local

import android.content.Context
import com.rs485npk.domain.model.DataType
import com.rs485npk.domain.model.ParameterConfig
import com.rs485npk.domain.model.SensorProfile
import com.rs485npk.domain.model.SerialConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SensorProfileManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    data class SensorProfileTemplate(
        val id: String,
        val name: String,
        val description: String,
        val defaultSerial: SerialConfig,
        val defaultParameters: List<ParameterConfig>
    )

    data class ProfileCollection(
        val version: Int,
        val profiles: List<SensorProfileTemplate>
    )

    suspend fun loadProfileTemplates(): ProfileCollection = withContext(Dispatchers.IO) {
        try {
            val inputStream = context.assets.open("sensor_profiles.json")
            val reader = BufferedReader(InputStreamReader(inputStream))
            val content = reader.readText()
            reader.close()
            parseProfileCollection(content)
        } catch (e: Exception) {
            ProfileCollection(1, getDefaultProfiles())
        }
    }

    private fun parseProfileCollection(json: String): ProfileCollection {
        val jsonObject = JSONObject(json)
        val version = jsonObject.optInt("version", 1)
        val profilesArray = jsonObject.getJSONArray("profiles")

        val profiles = mutableListOf<SensorProfileTemplate>()
        for (i in 0 until profilesArray.length()) {
            val profileObj = profilesArray.getJSONObject(i)

            val serialObj = profileObj.optJSONObject("defaultSerial") ?: JSONObject()
            val serialConfig = SerialConfig(
                baudRate = serialObj.optInt("baudRate", 9600),
                dataBits = serialObj.optInt("dataBits", 8),
                stopBits = serialObj.optInt("stopBits", 1),
                parity = serialObj.optString("parity", "NONE")
            )

            val paramsArray = profileObj.getJSONArray("defaultParameters")
            val parameters = mutableListOf<ParameterConfig>()
            for (j in 0 until paramsArray.length()) {
                val paramObj = paramsArray.getJSONObject(j)
                parameters.add(
                    ParameterConfig(
                        key = paramObj.getString("key"),
                        label = paramObj.getString("label"),
                        registerAddress = paramObj.getInt("registerAddress"),
                        dataType = DataType.valueOf(paramObj.optString("dataType", "INTEGER")),
                        scale = paramObj.optDouble("scale", 1.0).toFloat(),
                        unit = paramObj.optString("unit", ""),
                        enabled = paramObj.optBoolean("enabled", true)
                    )
                )
            }

            profiles.add(
                SensorProfileTemplate(
                    id = profileObj.getString("id"),
                    name = profileObj.getString("name"),
                    description = profileObj.optString("description", ""),
                    defaultSerial = serialConfig,
                    defaultParameters = parameters
                )
            )
        }

        return ProfileCollection(version, profiles)
    }

    fun createProfileFromTemplate(template: SensorProfileTemplate, name: String, slaveId: Int): SensorProfile {
        return SensorProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            slaveId = slaveId,
            parameters = template.defaultParameters.map { it.copy() },
            pollingInterval = 5000,
            serialConfig = template.defaultSerial
        )
    }

    private fun getDefaultProfiles(): List<SensorProfileTemplate> {
        return listOf(
            SensorProfileTemplate(
                id = "soil_npk_standard",
                name = "Soil NPK Standard",
                description = "Standard soil NPK sensor",
                defaultSerial = SerialConfig(),
                defaultParameters = listOf(
                    ParameterConfig("moisture", "Moisture", 0, DataType.INTEGER, 0.1f, "%", true),
                    ParameterConfig("temperature", "Temperature", 1, DataType.INTEGER, 0.1f, "°C", true),
                    ParameterConfig("ph", "pH Value", 3, DataType.INTEGER, 0.1f, "pH", true),
                    ParameterConfig("nitrogen", "Nitrogen", 1256, DataType.FLOAT_IEEE754, 1.0f, "mg/kg", true),
                    ParameterConfig("phosphorus", "Phosphorus", 1266, DataType.FLOAT_IEEE754, 1.0f, "mg/kg", true),
                    ParameterConfig("potassium", "Potassium", 1276, DataType.FLOAT_IEEE754, 1.0f, "mg/kg", true)
                )
            )
        )
    }
}
