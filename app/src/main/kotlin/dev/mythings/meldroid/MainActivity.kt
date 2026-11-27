package dev.mythings.meldroid

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import dev.mythings.meldroid.ui.CompareMode
import dev.mythings.meldroid.ui.CompareRequest
import dev.mythings.meldroid.ui.MeldroidApp
import dev.mythings.meldroid.ui.MeldroidTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val compareRequest = mutableStateOf<CompareRequest?>(null)
    private val allFilesAccess = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        allFilesAccess.value = Environment.isExternalStorageManager()
        compareRequest.value = parseCompareRequest(intent)
        setContent {
            MeldroidTheme {
                MeldroidApp(
                    initialRequest = compareRequest.value,
                    allFilesAccess = allFilesAccess.value,
                    onGrantAllFiles = ::openAllFilesSettings,
                    onRequestConsumed = { consumed ->
                        if (compareRequest.value == consumed) {
                            compareRequest.value = null
                        }
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        allFilesAccess.value = Environment.isExternalStorageManager()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        compareRequest.value = parseCompareRequest(intent)
    }

    private fun openAllFilesSettings() {
        startActivity(
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName"),
            ),
        )
    }
}

private fun parseCompareRequest(intent: Intent?): CompareRequest? {
    if (intent == null) return null
    if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
        val uris = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }.orEmpty()
        if (uris.size == 2) {
            return CompareRequest(left = uris[0], right = uris[1])
        }
    }
    if (intent.action != COMPARE_ACTION) return null
    val left = intent.getStringExtra("left")?.toUriOrNull() ?: return null
    val right = intent.getStringExtra("right")?.toUriOrNull() ?: return null
    return CompareRequest(
        left = left,
        right = right,
        leftLabel = intent.getStringExtra("left_label"),
        rightLabel = intent.getStringExtra("right_label"),
        mode = if (intent.getStringExtra("mode") == "folders") {
            CompareMode.FOLDERS
        } else {
            CompareMode.FILES
        },
    )
}

private fun String.toUriOrNull(): Uri? {
    val value = trim()
    if (value.isEmpty()) return null
    return if ("://" in value) Uri.parse(value) else Uri.fromFile(File(value))
}

const val COMPARE_ACTION = "dev.mythings.meldroid.action.COMPARE"
