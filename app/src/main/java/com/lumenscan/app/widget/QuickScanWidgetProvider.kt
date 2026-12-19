package com.lumenscan.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.lumenscan.app.MainActivity
import com.lumenscan.app.R
import com.lumenscan.app.utils.AppConstants

/**
 * Lightweight zero-dependency Home Screen widget offering 1-tap Quick Scan and Batch Scan actions.
 */
class QuickScanWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    private fun updateWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick_scan)
        views.setTextViewText(R.id.widget_title, AppConstants.appName(context))

        views.setOnClickPendingIntent(
            R.id.widget_btn_quick_scan,
            createLaunchPendingIntent(context, AppConstants.ACTION_QUICK_SCAN, 1001)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_batch_scan,
            createLaunchPendingIntent(context, AppConstants.ACTION_BATCH_SCAN, 1002)
        )
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun createLaunchPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
