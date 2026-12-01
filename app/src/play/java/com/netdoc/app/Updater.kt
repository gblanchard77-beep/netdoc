package com.netdoc.app

import android.content.Context
import com.netdoc.core.ReleaseInfo
import java.io.File

/** Google Play build: apps from Play must not update themselves, so this does nothing and the UI hides it. */
object Updater {
    const val enabled = false

    fun fetchLatest(): ReleaseInfo? = null

    fun download(ctx: Context, info: ReleaseInfo, onProgress: (Int) -> Unit): File {
        throw UnsupportedOperationException("Updates come from Google Play")
    }

    fun install(ctx: Context, apk: File) {
        throw UnsupportedOperationException("Updates come from Google Play")
    }
}
