package com.monetcarlos.monetsu.manager.adb

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Android 17 separates local network discovery from INTERNET permission. */
internal object LocalNetworkAccess {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    const val REQUESTED = "local_network_permission_requested"

    fun required(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 37 && context.applicationInfo.targetSdkVersion >= 37

    fun granted(context: Context): Boolean =
        !required(context) || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
}
