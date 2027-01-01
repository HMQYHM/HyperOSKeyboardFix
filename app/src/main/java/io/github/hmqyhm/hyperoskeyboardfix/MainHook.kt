package io.github.hmqyhm.hyperoskeyboardfix

import io.github.hmqyhm.hyperoskeyboardfix.hook.ConfigProviderClient
import io.github.hmqyhm.hyperoskeyboardfix.hook.ExactMiuiPolicyDiagnosticHook
import io.github.hmqyhm.hyperoskeyboardfix.hook.SystemProcessContext
import io.github.hmqyhm.hyperoskeyboardfix.hook.AutoImeController
import io.github.hmqyhm.hyperoskeyboardfix.hook.DirectInputChannelHook
import io.github.hmqyhm.hyperoskeyboardfix.utils.HookLog
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.callbacks.XC_LoadPackage

class MainHook : IXposedHookLoadPackage {
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        // Android 17 keeps the policy classes only in the system_server process.
        // SystemUI has no hooks in this module; loading there only caused
        // CONFIG_READ_FAILED because its Context does not match the system package.
        if (lpparam.packageName != "android") return
        HookLog.i("MODULE_LOADED")
        try {
            val context = SystemProcessContext.obtain()
            if (context == null) {
                HookLog.i(
                    "CONFIG_READ_FAILED\n" +
                        "stage=context_acquisition\n" +
                        "exception=ContextUnavailable",
                )
            } else {
                ConfigProviderClient.initialize(context)
                if (lpparam.packageName == "android") {
                    AutoImeController.initialize(context)
                }
            }
            if (lpparam.packageName == "android") {
                DirectInputChannelHook.install(lpparam.classLoader)
                ExactMiuiPolicyDiagnosticHook.install(lpparam.classLoader)
            }
        } catch (error: Throwable) {
            HookLog.e("Initialization failed", error)
        }
    }
}
