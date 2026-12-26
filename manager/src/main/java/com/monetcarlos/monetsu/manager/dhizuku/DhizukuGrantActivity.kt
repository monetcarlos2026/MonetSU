package com.monetcarlos.monetsu.manager.dhizuku

import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import androidx.activity.addCallback
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R

class DhizukuGrantActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val arguments = intent.extras?.takeIf { it.containsKey("uid") } ?: intent.getBundleExtra("bundle")
        val callback = arguments?.getBinder("request_permission_binder")
        val client = arguments?.getInt("uid", -1)?.let { DhizukuBridge.requested(this, it) }
        if (callback == null || client == null || intent.action != DhizukuBridge.ACTION) {
            callback?.let { reply(it, false) }
            finish()
            return
        }
        fun finishRequest(approved: Boolean) {
            reply(callback, approved && DhizukuBridge.authorize(this, client))
            finish()
        }
        val appLabel = runCatching {
            packageManager.getApplicationInfo(client.packageName, 0).loadLabel(packageManager).toString().take(80)
        }.getOrDefault(client.packageName)
        setFinishOnTouchOutside(false)
        onBackPressedDispatcher.addCallback(this) { finishRequest(false) }
        setContentView(ComposeView(this).apply {
            filterTouchesWhenObscured = true
            setContent {
                GlassDialogPanel(dialogWindow = window) {
                    FixedDialogLayout(
                        padding = 20.dp, spacing = 12.dp,
                        header = {
                            Label(stringResource(R.string.ms_allow_request, appLabel), 21, weight = FontWeight.Bold)
                        },
                        footer = {
                            Action(stringResource(R.string.ms_allow_once), Modifier.fillMaxWidth(), primary = true) {
                                identity.run { finishRequest(true) }
                            }
                            Action(stringResource(R.string.ms_deny), Modifier.fillMaxWidth()) { finishRequest(false) }
                        },
                    ) {
                        Label(client.packageName, 13, muted())
                        Label(stringResource(R.string.ms_dhizuku_grant_hint), 15, muted())
                    }
                }
            }
        })
        window.setLayout((resources.displayMetrics.widthPixels * .9f).toInt(), -2)
    }

    private fun reply(callback: IBinder, approved: Boolean) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken("com.rosan.dhizuku.aidl.IDhizukuRequestPermissionListener")
            data.writeInt(if (approved) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED)
            callback.transact(IBinder.FIRST_CALL_TRANSACTION, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: android.os.RemoteException) {
        } finally {
            data.recycle()
        }
    }
}
