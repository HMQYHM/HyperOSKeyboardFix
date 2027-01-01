package io.github.hmqyhm.hyperoskeyboardfix.hook

import android.view.InputDevice
import android.view.KeyEvent
import io.github.hmqyhm.hyperoskeyboardfix.utils.HookLog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * HyperOS asks [TARGET_CLASS]'s shouldSkipForFocusedApp(KeyEvent) at the start of
 * KeyGestureController's queueing, dispatching and unhandled-shortcut paths.
 *
 * HyperOS already uses this gate for a few built-in special windows. Extending it to the module's
 * own allowlisted foreground app keeps hardware shortcut candidates out of the system gesture
 * pipeline, so the original key events reach the app instead of being consumed.
 *
 * Older builds without this method are left untouched.
 */
object MiuiSkipFocusedAppHook {
    private const val TARGET_CLASS =
        "com.android.server.policy.MiuiKeyInterceptExtend"
    private const val METHOD_NAME = "shouldSkipForFocusedApp"

    fun install(classLoader: ClassLoader) {
        val clazz = try {
            XposedHelpers.findClassIfExists(TARGET_CLASS, classLoader)
        } catch (error: Throwable) {
            logHookException(TARGET_CLASS, "<class_lookup>", error)
            null
        }
        if (clazz == null) {
            HookLog.i(
                "MIUI_SKIP_FOCUSED_APP_HOOK_SKIPPED class=$TARGET_CLASS reason=not_found",
            )
            return
        }
        val method = clazz.declaredMethods.firstOrNull { candidate ->
            candidate.name == METHOD_NAME &&
                candidate.returnType == java.lang.Boolean.TYPE &&
                candidate.parameterTypes.size == 1 &&
                candidate.parameterTypes[0] == KeyEvent::class.java
        }
        if (method == null) {
            HookLog.i(
                "MIUI_SKIP_FOCUSED_APP_HOOK_SKIPPED class=${clazz.name} " +
                    "method=$METHOD_NAME reason=not_found",
            )
            return
        }
        try {
            XposedBridge.hookMethod(
                method,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val event = param.args.getOrNull(0) as? KeyEvent ?: return
                            val foreground = shortcutBypassForeground(event) ?: return
                            param.result = true
                            HookLog.i(
                                "MIUI_SKIP_FOCUSED_APP_ALLOWED method=$METHOD_NAME " +
                                    "action=${event.action} " +
                                    "keyName=${KeyEvent.keyCodeToString(event.keyCode)} " +
                                    "foreground=$foreground",
                            )
                        } catch (error: Throwable) {
                            logHookException(clazz.name, METHOD_NAME, error)
                        }
                    }
                },
            )
            HookLog.i(
                "MIUI_SKIP_FOCUSED_APP_HOOK_INSTALLED class=${clazz.name} " +
                    "method=$METHOD_NAME",
            )
        } catch (error: Throwable) {
            HookLog.i(
                "MIUI_SKIP_FOCUSED_APP_HOOK_SKIPPED class=${clazz.name} " +
                    "method=$METHOD_NAME reason=${error.javaClass.simpleName}",
            )
        }
    }

    /**
     * Only hardware shortcut candidates for an allowlisted foreground app are skipped.
     * Ordinary typing, system keys and module-injected macro events keep their normal path.
     */
    private fun shortcutBypassForeground(event: KeyEvent): String? {
        if (MacroExecutor.consumeInjectedEvent(event)) return null
        if (!isPhysicalKeyboardEvent(event)) return null
        if (!isShortcutCandidate(event)) return null
        val snapshot = ConfigProviderClient.snapshot()
        if (!snapshot.masterEnabled || !snapshot.allShortcutsEnabled) return null
        val foreground = AutoImeController.currentForegroundPackage() ?: return null
        if (foreground !in snapshot.whitelist) return null
        return foreground
    }

    private fun isPhysicalKeyboardEvent(event: KeyEvent): Boolean =
        event.deviceId >= 0 &&
            event.source and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD

    private fun isShortcutCandidate(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (
            keyCode == KeyEvent.KEYCODE_META_LEFT ||
            keyCode == KeyEvent.KEYCODE_META_RIGHT
        ) return true
        if (
            keyCode == KeyEvent.KEYCODE_ALT_LEFT ||
            keyCode == KeyEvent.KEYCODE_ALT_RIGHT
        ) return true
        if (
            keyCode == KeyEvent.KEYCODE_CTRL_LEFT ||
            keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
        ) return true
        if (keyCode in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12) return true
        return event.metaState and (
            KeyEvent.META_META_ON or
                KeyEvent.META_ALT_ON or
                KeyEvent.META_CTRL_ON or
                KeyEvent.META_FUNCTION_ON
            ) != 0
    }

    private fun logHookException(
        className: String,
        methodName: String,
        error: Throwable,
    ) {
        HookLog.i(
            "ERROR miui_skip_focused_app class=$className method=$methodName " +
                "exception=${error.javaClass.name}: ${error.message}",
        )
    }
}
