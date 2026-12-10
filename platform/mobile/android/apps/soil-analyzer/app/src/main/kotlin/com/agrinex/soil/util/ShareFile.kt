package com.agrinex.soil.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Shares a cache file with an explicit, read-only content URI. The FileProvider
 * authority is derived from the application id so debug builds work unchanged.
 */
fun shareFile(
    context: Context,
    file: File,
    mimeType: String,
    chooserTitle: String,
): Result<Unit> = runCatching {
    require(file.exists()) { "The file does not exist." }
    val authority = "${context.packageName}.fileprovider"
    val uri = FileProvider.getUriForFile(context, authority, file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, chooserTitle)
    if (context !is Activity) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
