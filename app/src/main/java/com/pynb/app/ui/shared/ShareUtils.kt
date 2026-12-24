package com.pynb.app.ui.shared

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pynb.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private const val MAX_IMPORT_BYTES = 25 * 1024 * 1024

fun datasetLoadSnippet(relativePath: String): String {
    val safeLiteral = relativePath.replace("\\", "\\\\").replace("\"", "\\\"")
    val lower = relativePath.lowercase()
    return when {
        lower.endsWith(".csv") -> "import pandas as pd\ndf = pd.read_csv(\"$safeLiteral\")\ndf.head()"
        lower.endsWith(".tsv") -> "import pandas as pd\ndf = pd.read_csv(\"$safeLiteral\", sep=\"\\t\")\ndf.head()"
        lower.endsWith(".json") -> "import pandas as pd\ndf = pd.read_json(\"$safeLiteral\")\ndf.head()"
        lower.endsWith(".xlsx") || lower.endsWith(".xls") -> "import pandas as pd\n# Requires %pip install openpyxl for .xlsx\ndf = pd.read_excel(\"$safeLiteral\")\ndf.head()"
        lower.endsWith(".parquet") -> "import pandas as pd\n# Note: Parquet requires pyarrow/fastparquet (native wheels not bundled)\ndf = pd.read_parquet(\"$safeLiteral\")\ndf.head()"
        else -> "with open(\"$safeLiteral\", \"r\", encoding=\"utf-8\") as f:\n    text = f.read()\nprint(text[:500])"
    }
}

fun shareWorkspaceFile(context: Context, absolutePath: String, mimeType: String): Boolean = runCatching {
    val file = File(absolutePath)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, file.name))
}.isSuccess

suspend fun readUriBytesWithName(context: Context, uri: Uri): Result<Pair<String, ByteArray>> =
    withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var name = "imported.ipynb"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        name = cursor.getString(idx) ?: name
                    }
                }
            }
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_IMPORT_BYTES) {
                        throw IllegalArgumentException("File exceeds ${MAX_IMPORT_BYTES / (1024 * 1024)} MB import limit")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: throw IllegalStateException("Unable to open selected file")
            name to bytes
        }
    }

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun canInstallUpdatePackages(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        true
    }
}

fun openInstallUnknownAppsSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    val permIntent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(permIntent) }.isSuccess
}

fun openAppNotificationSettings(context: Context): Boolean {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    return runCatching { context.startActivity(intent) }.isSuccess ||
        runCatching {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }.isSuccess
}

fun launchApkInstaller(context: Context, apkAbsolutePath: String): String? {
    if (!canInstallUpdatePackages(context)) {
        openInstallUnknownAppsSettings(context)
        return context.getString(R.string.ota_perm_install_snack)
    }
    return runCatching {
        val apkFile = File(apkAbsolutePath)
        val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }.exceptionOrNull()?.message
}
