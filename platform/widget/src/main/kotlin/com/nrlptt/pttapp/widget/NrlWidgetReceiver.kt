package com.nrlptt.pttapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionSnapshot
import com.nrlptt.pttapp.model.WidgetActionValidator
import com.nrlptt.pttapp.platform.widget.R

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

        fun refresh(context: Context) =
            context.sendBroadcast(Intent(context, NrlWidgetReceiver::class.java).setAction(ACTION_REFRESH))

        fun views(context: Context): RemoteViews {
            val snapshot = SnapshotStore(context).load()
            val views = RemoteViews(context.packageName, R.layout.nrl_status_widget)
            val isCalling = snapshot.isTransmitting || snapshot.isReceiving
            val isConnected = snapshot.connection == CompanionConnection.CONNECTED

            // Card background matching Hytera PDC680/690 SessionWidget gradients
            val bgRes = when {
                isCalling -> R.drawable.pdc_widget_bg_calling
                isConnected -> R.drawable.pdc_widget_bg_idle
                else -> R.drawable.pdc_widget_bg_offline
            }
            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)

            // Top-left mode pill (NRL / DMR / FMO) in the exact slot of "数字常规"
            views.setTextViewText(R.id.widget_mode_badge, snapshot.network.name)

            // Top-right status badge
            val statusBadge = when {
                snapshot.isTransmitting -> context.getString(R.string.widget_status_tx)
                snapshot.isReceiving -> context.getString(R.string.widget_status_rx)
                snapshot.connection == CompanionConnection.CONNECTED -> context.getString(R.string.widget_status_online)
                snapshot.connection == CompanionConnection.CONNECTING -> context.getString(R.string.widget_status_connecting)
                else -> context.getString(R.string.widget_status_offline)
            }
            views.setTextViewText(R.id.widget_state_badge, statusBadge)

            // Upper-middle folder/group row + main bold line
            val destination = snapshot.destination.trim().ifBlank { snapshot.network.name }
            val secondaryGroup = snapshot.groupLabel.trim().ifBlank { snapshot.network.name }
            val localCallsign = snapshot.callsign.trim()
            val incomingCallsign = snapshot.speaker.trim()

            when {
                snapshot.isTransmitting -> {
                    views.setTextViewText(R.id.widget_group, destination)
                    views.setTextViewText(
                        R.id.widget_title,
                        localCallsign.ifBlank { context.getString(R.string.widget_tx_title) },
                    )
                    views.setTextViewText(R.id.widget_footer_left, context.getString(R.string.widget_footer_tx))
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        incomingCallsign.ifBlank { localCallsign.ifBlank { destination } },
                    )
                }
                snapshot.isReceiving -> {
                    views.setTextViewText(R.id.widget_group, destination)
                    views.setTextViewText(
                        R.id.widget_title,
                        incomingCallsign.ifBlank { destination },
                    )
                    views.setTextViewText(R.id.widget_footer_left, context.getString(R.string.widget_footer_rx))
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        incomingCallsign.ifBlank { localCallsign.ifBlank { destination } },
                    )
                }
                else -> {
                    views.setTextViewText(R.id.widget_group, secondaryGroup)
                    views.setTextViewText(R.id.widget_title, destination)
                    val leftStatus = when (snapshot.connection) {
                        CompanionConnection.CONNECTED -> context.getString(R.string.widget_footer_connected)
                        CompanionConnection.CONNECTING -> context.getString(R.string.widget_footer_connecting)
                        CompanionConnection.ERROR -> context.getString(R.string.widget_footer_error)
                        CompanionConnection.DISCONNECTED -> context.getString(R.string.widget_footer_disconnected)
                    }
                    views.setTextViewText(R.id.widget_footer_left, leftStatus)
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        incomingCallsign.ifBlank { localCallsign.ifBlank { snapshot.network.name } },
                    )
                }
            }

            // Compact quick PTT controls on top-right
            views.setViewVisibility(R.id.widget_talk, if (isConnected && !snapshot.isTransmitting) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_stop, if (snapshot.isTransmitting) View.VISIBLE else View.GONE)

            val open = Intent().setClassName(context.packageName, "com.nrlptt.pttapp.MainActivity")
            val openPending = PendingIntent.getActivity(
                context,
                1,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_open, openPending)
            views.setOnClickPendingIntent(R.id.widget_mode_badge, openPending)
            views.setOnClickPendingIntent(R.id.widget_talk, actionIntent(context, 2, CompanionAction.Talk, snapshot))
            views.setOnClickPendingIntent(R.id.widget_stop, actionIntent(context, 3, CompanionAction.Stop, snapshot))
            return views
        }

        private fun actionIntent(
            context: Context,
            request: Int,
            action: CompanionAction,
            snapshot: CompanionSnapshot,
        ): PendingIntent {
            val value = if (action == CompanionAction.Stop) CompanionActionReceiver.ACTION_STOP else CompanionActionReceiver.ACTION_TALK
            val intent = Intent(context, CompanionActionReceiver::class.java).setAction(value)
                .putExtra(CompanionActionReceiver.EXTRA_TOKEN, snapshot.actionToken)
                .putExtra(CompanionActionReceiver.EXTRA_GENERATION, snapshot.generation)
            return PendingIntent.getBroadcast(
                context,
                request,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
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
