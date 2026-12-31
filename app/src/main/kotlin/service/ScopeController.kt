package top.ltfan.notdeveloper.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.libxposed.service.XposedService
import top.ltfan.notdeveloper.ModuleService
import top.ltfan.notdeveloper.log.Log

/** Requests scopes without removing packages selected in the framework manager. */
object ScopeController {
    val frameworkScope = setOf("system", "com.android.providers.settings")
    var scope: Set<String> by mutableStateOf(emptySet())
        private set

    var pending: Set<String> by mutableStateOf(emptySet())
        private set

    var failed: Set<String> by mutableStateOf(emptySet())
        private set

    fun sync(desired: Set<String>) {
        val service =
            ModuleService.service
                ?: run {
                    scope = emptySet()
                    pending = emptySet()
                    return
                }
        scope = runCatching { service.scope.toSet() }.getOrElse { scope }
        val toAdd = desired - scope - pending
        if (toAdd.isEmpty()) return
        pending += toAdd
        failed -= toAdd
        try {
            service.requestScope(
                toAdd.toList(),
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: List<String>) {
                        pending -= toAdd
                        scope += approved
                        failed += toAdd - approved.toSet()
                    }

                    override fun onScopeRequestFailed(message: String) {
                        pending -= toAdd
                        failed += toAdd
                        Log.w("Scope request failed: $message")
                    }
                },
            )
        } catch (e: Exception) {
            pending -= toAdd
            failed += toAdd
            Log.w("Failed to request scope ${toAdd.joinToString()}", e)
        }
    }
}
