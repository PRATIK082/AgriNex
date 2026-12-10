package com.agrinex.soil.app

import android.content.Context
import com.agrinex.soil.BuildConfig
import com.agrinex.soil.core.analysis.AssetModelRepository
import com.agrinex.soil.core.analysis.SoilAnalyzer
import com.agrinex.soil.core.data.RawScanStore
import com.agrinex.soil.core.data.SoilRepository
import com.agrinex.soil.core.data.db.AppDatabase
import com.agrinex.soil.core.data.settings.SettingsRepository
import com.agrinex.soil.core.net.DeviceConnection
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/**
 * Long-lived object graph. Everything here is process scoped; activities and
 * view models only hold references, never recreate the database or the session.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    val database: AppDatabase = AppDatabase.create(appContext)
    val rawScanStore: RawScanStore = RawScanStore(appContext)
    val repository: SoilRepository = SoilRepository(database, rawScanStore)
    val settingsRepository: SettingsRepository = SettingsRepository(appContext)
    val modelRepository: AssetModelRepository = AssetModelRepository(appContext)
    val analyzer: SoilAnalyzer = SoilAnalyzer()

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val deviceConnection: DeviceConnection = DeviceConnection(
        httpClient = okHttpClient,
        scope = applicationScope,
        debugBuild = BuildConfig.DEBUG,
    )
}
