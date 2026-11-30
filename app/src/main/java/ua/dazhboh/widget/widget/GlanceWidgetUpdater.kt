package ua.dazhboh.widget.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object GlanceWidgetUpdater {
    fun updateAllAsync(context: Context) {
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            updateAllNow(appCtx)
        }
    }

    suspend fun updateAllNow(context: Context) {
        val appCtx = context.applicationContext
        runCatching { DazhbohWidget2x2().updateAll(appCtx) }
        runCatching { DazhbohWidget4x2().updateAll(appCtx) }
        runCatching { DazhbohWidget4x3().updateAll(appCtx) }
    }
}
