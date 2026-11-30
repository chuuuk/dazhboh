package ua.dazhboh.widget.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.work.WorkScheduler

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appCtx = context.applicationContext
        DiagnosticLogStore.info("WIDGET", "Widget refresh action triggered")
        WorkScheduler.scheduleOneTime(appCtx, bypassCache = true)
        GlanceWidgetUpdater.updateAllNow(appCtx)
    }
}
