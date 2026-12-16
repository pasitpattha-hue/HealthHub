package com.example

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.di.DatabaseModule
import com.example.ui.screens.MainScreen
import com.example.ui.screens.MainScreenTab
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.HealthHubViewModel
import kotlinx.coroutines.flow.MutableStateFlow

data class SharedImagePayload(
    val id: Long = System.nanoTime(),
    val uri: Uri,
    val hint: String = ""
)

class MainActivity : ComponentActivity() {

    private val incomingSharedImage = MutableStateFlow<SharedImagePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (savedInstanceState == null) {
            extractSharedImagePayload(intent)?.let { incomingSharedImage.value = it }
        }
        val action = intent?.action
        val openEcosystemOnStart = action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
            action == "android.intent.action.VIEW_PERMISSION_USAGE"
        setContent {
            val sharedPayload by incomingSharedImage.collectAsState()
            val viewModel: HealthHubViewModel = viewModel(
                factory = DatabaseModule.provideViewModelFactory(applicationContext as Application)
            )
            val themeMode by viewModel.appThemeMode.collectAsState()
            SideEffect {
                val style = if (themeMode == AppThemeMode.LIGHT) {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            MyApplicationTheme(themeMode = themeMode) {
                HealthHubApp(
                    openEcosystemOnStart = openEcosystemOnStart,
                    sharedImagePayload = sharedPayload,
                    onConsumedSharedImage = { incomingSharedImage.value = null },
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedImagePayload(intent)?.let { incomingSharedImage.value = it }
    }

    private fun extractSharedImagePayload(intent: Intent?): SharedImagePayload? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val mime = intent.type.orEmpty()
        if (!mime.startsWith("image/")) return null

        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val resolvedUri = streamUri ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            ?: return null

        val hintText = intent.getStringExtra(Intent.EXTRA_TEXT)
            ?.takeIf { it.isNotBlank() && !it.startsWith("http") }
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()

        return SharedImagePayload(uri = resolvedUri, hint = hintText.trim())
    }
}

private fun decodeScaledBitmapFromContentUri(context: android.content.Context, uri: Uri, maxDim: Int = 1024): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        var sampleSize = 1
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        if (maxSide > maxDim) {
            while ((maxSide / sampleSize) > maxDim) {
                sampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun HealthHubApp(
    openEcosystemOnStart: Boolean = false,
    sharedImagePayload: SharedImagePayload? = null,
    onConsumedSharedImage: () -> Unit = {},
    viewModel: HealthHubViewModel = viewModel(
        factory = DatabaseModule.provideViewModelFactory(
            LocalContext.current.applicationContext as Application
        )
    )
) {
    val context = LocalContext.current
    LaunchedEffect(sharedImagePayload?.id) {
        val payload = sharedImagePayload ?: return@LaunchedEffect
        val bmp = decodeScaledBitmapFromContentUri(context, payload.uri)
        onConsumedSharedImage()
        if (bmp != null) {
            viewModel.selectTodayForDirectCapture()
            viewModel.selectTab(MainScreenTab.AI_LOGGER.index)
            viewModel.onSharedImageReceived(bmp, payload.hint)
        } else {
            viewModel.showSnackbar("⚠️ ไม่สามารถอ่านไฟล์รูปภาพที่ส่งเข้ามาได้")
        }
    }

    MainScreen(
        viewModel = viewModel,
        openEcosystemOnStart = openEcosystemOnStart
    )
}
