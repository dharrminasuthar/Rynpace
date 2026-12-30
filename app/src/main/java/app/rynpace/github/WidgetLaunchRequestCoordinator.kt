package app.rynpace.github

import android.content.Intent
import android.os.Bundle
import app.rynpace.github.widget.CoreMetricWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Main-thread handoff for singleTop intents. Old widgets need no request ID. */
internal class WidgetLaunchRequestCoordinator {
    data class Request(val action: String, val id: String?)
    private val pending = MutableStateFlow<Request?>(null)
    val pendingRequest = pending.asStateFlow()
    private val handled = ArrayDeque<String>()

    fun enqueueFromIntent(intent: Intent?, consumeExtra: Boolean): Boolean {
        val action = intent?.getStringExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION) ?: return false
        val id = intent.getStringExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_REQUEST_ID)
            ?.takeIf { it.length in 1..128 }
        if (consumeExtra) {
            intent.removeExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION)
            intent.removeExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_REQUEST_ID)
        }
        if (action != CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL &&
            action != CoreMetricWidgetProvider.LAUNCH_ACTION_WATER &&
            action != CoreMetricWidgetProvider.LAUNCH_ACTION_TRAIN) return false
        if (id != null && (id in handled || pending.value?.id == id)) return false
        pending.value = Request(action, id)
        return true
    }

    fun discard() { pending.value = null }

    fun consumeIfReady(isAppLocked: Boolean): Request? {
        if (isAppLocked) return null
        val request = pending.value ?: return null
        pending.value = null
        request.id?.let {
            handled.addLast(it)
            if (handled.size > 32) handled.removeFirst()
        }
        return request
    }

    fun saveToBundle(bundle: Bundle) {
        bundle.putString("pending_widget_launch", pending.value?.action)
        bundle.putString("pending_widget_id", pending.value?.id)
        bundle.putStringArrayList("handled_widget_ids", ArrayList(handled))
    }

    fun restoreFromBundle(bundle: Bundle?) {
        if (bundle == null) return
        handled.clear()
        handled.addAll(bundle.getStringArrayList("handled_widget_ids").orEmpty().takeLast(32))
        pending.value = bundle.getString("pending_widget_launch")?.let {
            Request(it, bundle.getString("pending_widget_id"))
        }
    }
}
