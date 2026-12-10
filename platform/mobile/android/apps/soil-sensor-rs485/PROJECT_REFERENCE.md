# RS485 NPK Android App - Project Reference

## Build Command

Prerequisites: Android SDK + JDK 17.

```bash
# Linux/macOS
./gradlew assembleDebug

# Windows (PowerShell)
.\gradlew.bat assembleDebug
```

**APK Location:** `app/build/outputs/apk/debug/app-debug.apk` (generated locally; not committed)

---

## Project Structure

```
app/src/main/
├── kotlin/com/rs485npk/
│   ├── data/
│   │   ├── local/
│   │   │   ├── PreferencesManager.kt      # DataStore settings (theme, serial, app settings)
│   │   │   ├── SensorProfileManager.kt     # Load sensor profile templates from JSON
│   │   │   └── dao/                       # Room database DAOs
│   │   ├── remote/
│   │   │   └── ModbusManager.kt           # USB/RS485 Modbus RTU communication
│   │   └── repository/
│   │       └── NPKRepositoryImpl.kt       # Repository implementation
│   ├── domain/
│   │   ├── model/
│   │   │   ├── SensorModels.kt           # SensorProfile, ParameterConfig, SerialConfig, AppSettings
│   │   │   └── SensorReading.kt          # SensorReading data class
│   │   └── repository/
│   │       └── NPKRepository.kt          # Repository interface
│   ├── presentation/
│   │   ├── components/
│   │   │   ├── CommonComponents.kt        # ParameterValue, SensorCard, EmptyState
│   │   │   └── Dialogs.kt                # AddSensorDialog, EditSensorDialog, ParameterConfigDialog
│   │   ├── navigation/
│   │   │   └── AppNavigation.kt          # Navigation setup (Dashboard, Charts, History, Settings)
│   │   ├── screens/
│   │   │   ├── charts/
│   │   │   │   └── ChartScreen.kt        # Trend charts with LIVE/HISTORY toggle
│   │   │   ├── dashboard/
│   │   │   │   └── DashboardScreen.kt    # Main screen, sensor cards, controls, log panel
│   │   │   ├── history/
│   │   │   │   └── HistoryScreen.kt      # History list, export reports, exported files dialog
│   │   │   └── settings/
│   │   │       └── SettingsScreen.kt     # Settings, sensors, serial config
│   │   ├── theme/
│   │   │   └── AppThemeHelper.kt        # Theme colors
│   │   └── viewmodel/
│   │       └── MainViewModel.kt          # Main ViewModel with all states
│   └── util/
│       ├── ConfigManager.kt              # Default profile creation
│       └── ExportUtils.kt                # CSV, PDF, HTML export
└── assets/
    └── sensor_profiles.json              # Pre-configured sensor profiles with thresholds
```

---

## Key Files Reference

### 1. ModbusManager.kt (`data/remote/`)
**Purpose:** USB/RS485 Modbus RTU communication
**Key States:**
- `isConnected` - USB connection status
- `latestReading` - Current sensor reading
- `commLogs` - Communication log entries
- `liveReadings` - Live poll data buffer

**Key Methods:**
- `connect(driver, baudRate, dataBits, stopBits, parity)` - Connect to USB device
- `disconnect()` - Disconnect
- `startPolling(profiles, interval, simultaneous)` - Start auto polling
- `stopPolling()` - Stop polling
- `readSingleSensor(profile)` - Manual read
- `setLoggingEnabled(enabled)` - Toggle logging
- `clearLogs()` - Clear log buffer
- `addLiveReading(sensorId, sensorName, values)` - Store live reading

**Log Buffer:** 10MB max, 5000 entries max, auto-rotating

---

### 2. SensorModels.kt (`domain/model/`)
**Key Data Classes:**
```kotlin
data class ParameterConfig(
    val key: String,
    val label: String,
    val registerAddress: Int?,
    val dataType: DataType,
    val scale: Float,
    val unit: String,
    val enabled: Boolean = true,
    val minValue: Float? = null,       // Critical min
    val maxValue: Float? = null,        // Critical max
    val warningMin: Float? = null,       // Warning min
    val warningMax: Float? = null       // Warning max
) {
    fun isValueInWarningRange(value: Float?): Boolean
    fun isValueCritical(value: Float?): Boolean
}

data class SensorProfile(
    val id: String,
    val name: String,
    val slaveId: Int,
    val parameters: List<ParameterConfig>,
    val pollingInterval: Int = 5000,
    val serialConfig: SerialConfig = SerialConfig()
)

data class AppSettings(
    val pollingInterval: Int = 5000,
    val autoStartPolling: Boolean = false,
    val loggingEnabled: Boolean = true,
    val autoSaveReadings: Boolean = true
)
```

---

### 3. sensor_profiles.json (`assets/`)
**Purpose:** Pre-configured sensor profiles with warning thresholds
**Structure:**
```json
{
  "profiles": [{
    "id": "soil_npk_standard",
    "name": "Soil NPK Standard",
    "defaultSerial": { "baudRate": 9600, "dataBits": 8, "stopBits": 1, "parity": "NONE" },
    "defaultParameters": [
      {
        "key": "moisture",
        "label": "Moisture",
        "registerAddress": 0,
        "dataType": "INTEGER",
        "scale": 0.1,
        "unit": "%",
        "enabled": true,
        "minValue": 0.0,
        "maxValue": 100.0,
        "warningMin": 10.0,
        "warningMax": 90.0
      }
    ]
  }]
}
```

---

### 4. MainViewModel.kt (`presentation/viewmodel/`)
**Key States:**
- `sensorProfiles` - List of configured sensors
- `isConnected` - USB connection status
- `isPolling` - Polling status
- `latestReading` - Current reading
- `commLogs` - Communication logs
- `liveReadings` - Live poll data
- `exportedFiles` - List of exported reports
- `exportStatus` - Export status (Idle, Loading, Success, Error)

**Key Methods:**
- `connectDevice(driver, baudRate, dataBits, stopBits, parity)` - Connect USB
- `disconnectDevice()` - Disconnect USB
- `startPolling(sensors, mode)` - Start polling
- `stopPolling()` - Stop polling
- `readSingleSensor(profile)` - Manual read
- `setLoggingEnabled(enabled)` - Toggle logging
- `clearLogs()` - Clear logs
- `getLogSizeBytes()` - Get current log size
- `exportSingleSensorReport(sensorId, format)` - Export single sensor
- `exportMultipleSensorReport(sensorIds, format)` - Export multiple sensors
- `exportAllSensorsReport(format)` - Export all sensors
- `saveAppSettings(settings)` - Save app settings
- `saveSensorProfile(profile)` - Save sensor profile

---

### 5. DashboardScreen.kt (`presentation/screens/dashboard/`)
**Key UI Components:**
- **TopBar:** Title with connection status, log panel toggle, USB connect, charts, history, settings
- **ControlPanel:** Start/Stop/Read buttons, logging toggle
- **ExpandableSensorCard:** Shows sensor with expandable parameters
- **CommLogPanel:** Slide-out log viewer with size indicator and clear button
- **USBConnectionDialog:** Device selection and serial settings
- **ManualReadDialog:** Select sensor to read

**Key Functions:**
- `formatLogSize(bytes: Int): String` - Format log size for display

---

### 6. ChartScreen.kt (`presentation/screens/charts/`)
**Key Features:**
- Data source toggle: LIVE_POLL | HISTORY
- Parameter selector dropdown
- Time range filter: 1h, 6h, 24h, 7d, All
- Line chart visualization
- Statistics: Min, Max, Avg, Count
- Recent readings list

---

### 7. HistoryScreen.kt (`presentation/screens/history/`)
**Key Features:**
- Data summary by sensor
- Filter by sensor and date range
- **Export Report Dialog:** Select sensors and format (CSV/PDF/HTML)
- **Exported Files Dialog:** View all exported reports, tap to open
- Clear all history

---

## Color Coding for Warnings
- **Warning (orange #FF6B00):** Value exceeds warningMin or warningMax
- **Critical (dark red #8B0000):** Value exceeds minValue or maxValue

---

## Common Tasks

### Add New Parameter Type
1. Add to `sensor_profiles.json` with key, label, registerAddress, thresholds
2. Add color to `AppThemeHelper.kt` if needed
3. Add to `DashboardScreen.kt` paramColors map

### Add New Screen
1. Create screen composable in `presentation/screens/`
2. Add route to `Screen` sealed class in `AppNavigation.kt`
3. Add composable to `AppNavHost` with necessary state parameters

### Modify Modbus Protocol
1. Edit `ModbusManager.kt`
2. Key methods: `readHoldingRegister`, `readFloatRegister`, `writeRegister`
3. CRC16 is in `calculateCRC16` method

### Change Default Settings
1. `AppSettings` defaults in `SensorModels.kt`
2. `SerialSettings` defaults in `SensorModels.kt`
3. Preferences default values in `PreferencesManager.kt`

---

## Build Output
- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **Size:** ~68 MB
