package com.nrlptt.pttapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionNetwork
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

            // Row 1: Dedicated top-left mode badge (NRL / DMR / FMO)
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

            val destination = snapshot.destination.trim().ifBlank { snapshot.network.name }
            val secondaryGroup = snapshot.groupLabel.trim().ifBlank { snapshot.network.name }
            val localCallsign = snapshot.callsign.trim()
            val incomingCallsign = snapshot.speaker.trim()
            val channelCode = snapshot.channelCode.trim()
            val channelName = snapshot.channelName.trim()

            when {
                snapshot.isTransmitting -> {
                    val activeGroupLine = formatCallingGroupLine(snapshot, destination, channelCode, channelName)
                    views.setTextViewText(R.id.widget_group, activeGroupLine)
                    views.setTextViewTextSize(R.id.widget_group, TypedValue.COMPLEX_UNIT_SP, if (snapshot.network == CompanionNetwork.DMR) 19f else 17f)
                    views.setTextColor(R.id.widget_group, COLOR_WHITE)
                    views.setTextViewText(
                        R.id.widget_title,
                        localCallsign.ifBlank { context.getString(R.string.widget_tx_title) },
                    )
                    views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, 23f)
                    views.setViewVisibility(R.id.widget_detail, View.GONE)
                    views.setTextViewText(R.id.widget_footer_left, context.getString(R.string.widget_footer_tx))
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        localCallsign.ifBlank { destination },
                    )
                }
                snapshot.isReceiving -> {
                    val activeGroupLine = formatCallingGroupLine(snapshot, destination, channelCode, channelName)
                    views.setTextViewText(R.id.widget_group, activeGroupLine)
                    views.setTextViewTextSize(R.id.widget_group, TypedValue.COMPLEX_UNIT_SP, if (snapshot.network == CompanionNetwork.DMR) 19f else 17f)
                    views.setTextColor(R.id.widget_group, COLOR_WHITE)
                    views.setTextViewText(
                        R.id.widget_title,
                        incomingCallsign.ifBlank { destination },
                    )
                    views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, 23f)
                    views.setViewVisibility(R.id.widget_detail, View.GONE)
                    views.setTextViewText(R.id.widget_footer_left, context.getString(R.string.widget_footer_rx))
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        localCallsign.ifBlank { incomingCallsign.ifBlank { destination } },
                    )
                }
                else -> {
                    // Standby: keep server/network in top subtle row, split code & name onto separate bold lines
                    views.setTextViewText(R.id.widget_group, secondaryGroup)
                    views.setTextViewTextSize(R.id.widget_group, TypedValue.COMPLEX_UNIT_SP, 13f)
                    views.setTextColor(R.id.widget_group, COLOR_SECONDARY_WHITE)

                    val (primaryLine, detailLine) = formatStandbyLines(snapshot, destination, channelCode, channelName)
                    views.setTextViewText(R.id.widget_title, primaryLine)
                    views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, if (detailLine.isNotEmpty()) 21f else 23f)
                    if (detailLine.isNotEmpty()) {
                        views.setTextViewText(R.id.widget_detail, detailLine)
                        views.setViewVisibility(R.id.widget_detail, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_detail, View.GONE)
                    }

                    val leftStatus = when (snapshot.connection) {
                        CompanionConnection.CONNECTED -> context.getString(R.string.widget_footer_connected)
                        CompanionConnection.CONNECTING -> context.getString(R.string.widget_footer_connecting)
                        CompanionConnection.ERROR -> context.getString(R.string.widget_footer_error)
                        CompanionConnection.DISCONNECTED -> context.getString(R.string.widget_footer_disconnected)
                    }
                    views.setTextViewText(R.id.widget_footer_left, leftStatus)
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        localCallsign.ifBlank { snapshot.network.name },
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

        private fun formatCallingGroupLine(
            snapshot: CompanionSnapshot,
            destination: String,
            channelCode: String,
            channelName: String,
        ): String = when (snapshot.network) {
            CompanionNetwork.DMR -> when {
                channelCode.isNotEmpty() && channelName.isNotEmpty() -> "$channelCode · $channelName"
                channelCode.isNotEmpty() -> channelCode
                else -> destination
            }
            CompanionNetwork.NRL -> when {
                channelName.isNotEmpty() && channelCode.isNotEmpty() -> "$channelName ($channelCode)"
                channelName.isNotEmpty() -> channelName
                else -> destination
            }
            CompanionNetwork.FMO -> channelName.ifEmpty { destination }
        }

        private fun formatStandbyLines(
            snapshot: CompanionSnapshot,
            destination: String,
            channelCode: String,
            channelName: String,
        ): Pair<String, String> = when (snapshot.network) {
            CompanionNetwork.DMR -> {
                val primary = channelCode.ifEmpty { destination }
                val detail = channelName.takeIf { it.isNotEmpty() && !primary.contains(it) }.orEmpty()
                primary to detail
            }
            CompanionNetwork.NRL -> {
                val primary = channelName.ifEmpty { destination }
                val detail = channelCode.takeIf { it.isNotEmpty() && !primary.contains(it) }.orEmpty()
                primary to detail
            }
            CompanionNetwork.FMO -> {
                val primary = channelName.ifEmpty { destination }
                val detail = channelCode.takeIf { it.isNotEmpty() && !primary.equals(it, ignoreCase = true) }.orEmpty()
                primary to detail
            }
        }

        private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
        private const val COLOR_SECONDARY_WHITE = 0xD9FFFFFF.toInt()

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
