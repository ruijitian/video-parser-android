package com.example.videoparser

import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CompletableDeferred

private class PermissionRequest { var pending: CompletableDeferred<Boolean>? = null }

@Composable
internal fun rememberMediaWriteAccess(): suspend () -> Unit {
    val context = LocalContext.current
    val request = remember { PermissionRequest() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        request.pending?.complete(granted)
        request.pending = null
    }
    return {
        if (Build.VERSION.SDK_INT < 29 && context.checkSelfPermission(WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            val result = request.pending ?: CompletableDeferred<Boolean>().also {
                request.pending = it
                try { launcher.launch(WRITE_EXTERNAL_STORAGE) } catch (e: Exception) { request.pending = null; throw e }
            }
            check(result.await()) { "未获得存储权限，请在系统设置中允许后重试" }
        }
    }
}
