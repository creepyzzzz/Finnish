package com.basharat.neet.widget

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/**
 * Debounces task writes from the app into one widget redraw, off the main thread (v0.14.0: 120 ms, was 300, so the
 * home screen follows the app at once), then re-arms task reminders (Reminders.sync).
 */
class WidgetSync(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        @OptIn(FlowPreview::class)
        scope.launch {
            requests.debounce(120).collect {
                // v0.25.0: a tick made on the widget redraws on its own beat; an app-side redraw waits for it.
                val wait = WidgetTicks.quietUntil - WidgetTicks.clock()
                if (wait in 1L..WidgetTicks.LandMs) kotlinx.coroutines.delay(wait)
                runCatching { WidgetRenderer.renderAll(context) }
                runCatching { com.basharat.neet.notify.Reminders.sync(context) }
            }
        }
    }

    fun request() {
        requests.tryEmit(Unit)
    }
}
