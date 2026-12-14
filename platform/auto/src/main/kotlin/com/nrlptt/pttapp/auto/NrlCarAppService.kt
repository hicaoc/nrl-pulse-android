package com.nrlptt.pttapp.auto

import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.widget.CompanionActionBus
import com.nrlptt.pttapp.platform.auto.R

class NrlCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        return HostValidator.Builder(this).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()
    }
    override fun onCreateSession(): Session = NrlCarSession()
    override fun onDestroy() {
        CompanionActionBus.actions.tryEmit(CompanionAction.Stop)
        super.onDestroy()
    }
}

class NrlCarSession : Session() {
    override fun onCreateScreen(intent: android.content.Intent): Screen = TalkScreen(carContext)
}

class TalkScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val snapshot = CarRepository(carContext).snapshot()
        return MessageTemplate.Builder(snapshot.subtitle).setTitle(snapshot.title)
            .addAction(Action.Builder().setTitle(carContext.getString(if (snapshot.isTransmitting) R.string.auto_end else R.string.auto_talk))
                .setOnClickListener {
                    CompanionActionBus.actions.tryEmit(if (snapshot.isTransmitting) CompanionAction.Stop else CompanionAction.Talk)
                    invalidate()
                }.build())
            .addAction(Action.Builder().setTitle(carContext.getString(R.string.auto_rooms)).setOnClickListener { screenManager.push(RoomsScreen(carContext)) }.build())
            .build()
    }
}

class RoomsScreen(carContext: CarContext, private val recentOnly: Boolean = false, private val page: Int = 0) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val repository = CarRepository(carContext)
        val rooms = repository.rooms(recentOnly)
        val list = ItemList.Builder()
        repository.page(rooms, page).forEach { room ->
            list.addItem(Row.Builder().setTitle(room.name).addText(carContext.getString(R.string.auto_online_speaker, room.online, room.speaker))
                .setOnClickListener {
                    CompanionActionBus.actions.tryEmit(CompanionAction.Join(room.id.toString()))
                    screenManager.pop()
                }.build())
        }
        if (rooms.size > (page + 1) * 6) list.addItem(Row.Builder().setTitle(carContext.getString(R.string.auto_next)).setOnClickListener {
            screenManager.push(RoomsScreen(carContext, recentOnly, page + 1))
        }.build())
        return ListTemplate.Builder().setSingleList(list.build()).setTitle(carContext.getString(if (recentOnly) R.string.auto_recent_rooms else R.string.auto_all_rooms))
            .setHeaderAction(Action.BACK).addAction(Action.Builder().setTitle(carContext.getString(if (recentOnly) R.string.auto_all else R.string.auto_recent)).setOnClickListener {
                screenManager.push(RoomsScreen(carContext, !recentOnly))
            }.build()).build()
    }
}
