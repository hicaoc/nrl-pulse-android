package com.nrlptt.pttapp.widget

import com.nrlptt.pttapp.platform.widget.R

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.CompanionNetwork
import com.nrlptt.pttapp.model.WidgetActionValidator

class NrlWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { manager.updateAppWidget(it, views(context)) }
    }
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val manager = AppWidgetManager.getInstance(context)
            onUpdate(context, manager, manager.getAppWidgetIds(ComponentName(context, NrlWidgetReceiver::class.java)))
        }
    }
    companion object {
        const val ACTION_REFRESH = "com.nrlptt.pttapp.widget.REFRESH"
        fun refresh(context: Context) = context.sendBroadcast(Intent(context, NrlWidgetReceiver::class.java).setAction(ACTION_REFRESH))
        fun views(context: Context): RemoteViews {
            val snapshot = SnapshotStore(context).load()
            val views = RemoteViews(context.packageName, R.layout.nrl_status_widget)
            views.setTextViewText(R.id.widget_title, snapshot.title)
            views.setTextViewText(R.id.widget_subtitle, snapshot.subtitle)
            views.setInt(R.id.widget_root, "setBackgroundColor", when (snapshot.network) {
                CompanionNetwork.NRL -> 0xff153c32.toInt()
                CompanionNetwork.DMR -> 0xff49351c.toInt()
                CompanionNetwork.FMO -> 0xff17354d.toInt()
            })
            val open = Intent().setClassName(context.packageName, "com.nrlptt.pttapp.MainActivity")
            views.setOnClickPendingIntent(R.id.widget_open, PendingIntent.getActivity(context, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            views.setOnClickPendingIntent(R.id.widget_talk, actionIntent(context, 2, CompanionAction.Talk, snapshot))
            views.setOnClickPendingIntent(R.id.widget_stop, actionIntent(context, 3, CompanionAction.Stop, snapshot))
            return views
        }
        private fun actionIntent(context: Context, request: Int, action: CompanionAction, snapshot: com.nrlptt.pttapp.model.CompanionSnapshot): PendingIntent {
            val value = if (action == CompanionAction.Stop) CompanionActionReceiver.ACTION_STOP else CompanionActionReceiver.ACTION_TALK
            val intent = Intent(context, CompanionActionReceiver::class.java).setAction(value)
                .putExtra(CompanionActionReceiver.EXTRA_TOKEN, snapshot.actionToken)
                .putExtra(CompanionActionReceiver.EXTRA_GENERATION, snapshot.generation)
            return PendingIntent.getBroadcast(context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}

class CompanionActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val snapshot = SnapshotStore(context).load()
        val action = if (intent.action == ACTION_STOP) CompanionAction.Stop else CompanionAction.Talk
        val token = intent.getStringExtra(EXTRA_TOKEN).orEmpty()
        val generation = intent.getLongExtra(EXTRA_GENERATION, -1)
        if (!WidgetActionValidator.validate(snapshot, action, token, generation, System.currentTimeMillis())) return
        if (CompanionActionBus.subscriptionCount.value > 0) CompanionActionBus.actions.tryEmit(action)
        else {
            val launch = Intent(intent.action).setClassName(context.packageName, "com.nrlptt.pttapp.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(intent.action, true).putExtra(EXTRA_TOKEN, token).putExtra(EXTRA_GENERATION, generation)
            context.startActivity(launch)
        }
    }
    companion object {
        const val ACTION_TALK = "com.nrlptt.pttapp.companion.TALK"
        const val ACTION_STOP = "com.nrlptt.pttapp.companion.STOP"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_GENERATION = "generation"
    }
}
