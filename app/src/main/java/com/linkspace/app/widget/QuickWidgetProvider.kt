package com.linkspace.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.linkspace.app.MainActivity
import com.linkspace.app.R

/** Home-screen shortcuts: Save, Search, Revisit. Static, so it never needs a refresh and reads no data. */
class QuickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick).apply {
            setOnClickPendingIntent(R.id.widget_save, launch(context, QuickAction.SAVE))
            setOnClickPendingIntent(R.id.widget_search, launch(context, QuickAction.SEARCH))
            setOnClickPendingIntent(R.id.widget_revisit, launch(context, QuickAction.REVISIT))
        }
        manager.updateAppWidget(appWidgetIds, views)
    }

    private fun launch(context: Context, action: QuickAction): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_QUICK_ACTION, action.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, action.ordinal, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val EXTRA_QUICK_ACTION = "quick_action"
    }
}

enum class QuickAction {
    SAVE, SEARCH, REVISIT;

    companion object {
        /** Anything else, including a missing or foreign value, means no action. */
        fun fromIntent(intent: Intent): QuickAction? =
            intent.getStringExtra(QuickWidgetProvider.EXTRA_QUICK_ACTION)?.let { n -> entries.firstOrNull { it.name == n } }
    }
}
