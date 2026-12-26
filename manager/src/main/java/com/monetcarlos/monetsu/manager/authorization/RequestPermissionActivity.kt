// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.authorization

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.addCallback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants.*
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RequestPermissionActivity : LocalizedActivity() {
    private var sent = false
    private fun decide(allow:Boolean, once:Boolean=true) {
        if (sent) return
        sent = true
        val data = Bundle().apply {
            putBoolean(REQUEST_PERMISSION_REPLY_ALLOWED, allow)
            putBoolean(REQUEST_PERMISSION_REPLY_IS_ONETIME, once)
        }
        runCatching {
            MonetSU.dispatchPermissionConfirmationResult(intent.getIntExtra("uid",-1),
                intent.getIntExtra("pid",-1),intent.getIntExtra("requestCode",-1),data)
        }
        finish()
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val ai = intent.getParcelableExtra<ApplicationInfo>("applicationInfo")
        if(ai==null || ai.uid!=intent.getIntExtra("uid",-1) || intent.getIntExtra("pid",-1)<=0) { finish(); return }
        setFinishOnTouchOutside(false)
        onBackPressedDispatcher.addCallback(this) { decide(false) }
        lifecycleScope.launch {
            var attempts = 0
            while(!MonetSU.pingBinder() && attempts++<50) delay(100)
            if(!MonetSU.pingBinder()) { finish(); return@launch }
            val mode = runCatching { if (MonetSU.getUid()==0) "Root" else "ADB" }.getOrElse { finish(); return@launch }
            val name = runCatching { ai.loadLabel(packageManager).toString().lineSequence().first().take(60) }.getOrDefault(ai.packageName)
            setContentView(ComposeView(this@RequestPermissionActivity).apply {
                filterTouchesWhenObscured = true
                setContent {
                    val entrance = rememberDialogEntrance()
                    GlassDialogPanel(Modifier.dialogEntrance(entrance), dialogWindow = window) {
                        FixedDialogLayout(
                            padding = 20.dp, spacing = 12.dp,
                            header = {
                                Label("MonetSU",15,accent(),FontWeight.SemiBold)
                                Label(stringResource(R.string.ms_allow_request, name),21,weight=FontWeight.Bold,lines=3)
                            },
                            footer = {
                                Action(stringResource(R.string.ms_allow_always),Modifier.fillMaxWidth(),true) { identity.run { decide(true, false) } }
                                Action(stringResource(R.string.ms_allow_once),Modifier.fillMaxWidth()) { identity.run { decide(true) } }
                                Action(stringResource(R.string.ms_deny),Modifier.fillMaxWidth()) { decide(false) }
                            },
                        ) {
                            Label(ai.packageName,13,muted())
                            Label(stringResource(R.string.ms_allow_details, mode),15)
                        }
                    }
                }
            })
            window.setLayout((resources.displayMetrics.widthPixels*.9f).toInt().coerceAtMost((420*resources.displayMetrics.density).toInt()),-2)
        }
    }
}
