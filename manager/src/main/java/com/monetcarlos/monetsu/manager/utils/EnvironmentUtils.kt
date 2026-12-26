// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.utils

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.SystemProperties
import java.io.File

object EnvironmentUtils {

    @JvmStatic
    fun isWatch(context: Context): Boolean {
        return (context.getSystemService(UiModeManager::class.java).currentModeType
                == Configuration.UI_MODE_TYPE_WATCH)
    }

    fun isRooted(): Boolean {
        return System.getenv("PATH")?.split(File.pathSeparatorChar)?.find { File("$it/su").exists() } != null
    }

    fun getAdbTcpCandidatePorts(): List<Int> =
        listOf("service.adb.tcp.port", "persist.adb.tcp.port").mapNotNull { name ->
            runCatching { SystemProperties.getInt(name, -1) }.getOrNull()?.takeIf { it in 1024..65535 }
        }.distinct()

    fun getAdbTcpPort(): Int = getAdbTcpCandidatePorts().firstOrNull() ?: -1

    fun getAdbTlsPort(): Int? = runCatching {
        SystemProperties.getInt("service.adb.tls.port", -1)
    }.getOrNull()?.takeIf { it in 1..65535 }
}
