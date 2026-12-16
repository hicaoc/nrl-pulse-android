package com.nrlptt.pttapp.ui.screens

import com.nrlptt.pttapp.R
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.RoomListReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.model.GroupSortMode
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup
import com.nrlptt.pttapp.ui.AdaptiveLayoutPolicy
import com.nrlptt.pttapp.ui.components.NetworkSwitcher
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.components.SectionHeader
import com.nrlptt.pttapp.ui.components.StatusChip
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlPurple
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlSky
import com.nrlptt.pttapp.ui.theme.NrlTeal

@Composable
fun ConnectionScreen(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    onLogin: () -> Unit = {},
    layoutPolicy: AdaptiveLayoutPolicy? = null,
) {
    when (state.selectedNetwork) {
        NetworkMode.NRL -> NrlGroupsScreen(state, dispatch, onLogin, layoutPolicy)
        NetworkMode.DMR -> DmrConnectionScreen(state, dispatch)
        NetworkMode.FMO -> FmoConnectionScreen(state, dispatch)
    }
}

private val NrlMonitorTint = Color(0xFF248F94)
private val NrlOnlineDotGreen = Color(0xFF33A654)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun NrlGroupsScreen(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    onLogin: () -> Unit,
    layoutPolicy: AdaptiveLayoutPolicy? = null,
) {
    var query by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<PttGroup?>(null) }
    val splitDetail = detail != null && layoutPolicy?.twoPane == true
    if (detail != null && !splitDetail) {
        GroupDetailScreen(state, detail!!, dispatch) { detail = null }
        return
    }
    val activeRooms = remember(state.groups, state.activeRoomIds, query, state.groupSortMode) {
        RoomListReducer.filter(state.groups, state.activeRoomIds, showAll = false, query = query, sortMode = state.groupSortMode)
    }
    val allRooms = remember(state.groups, state.activeRoomIds, query, state.groupSortMode) {
        RoomListReducer.filter(state.groups, state.activeRoomIds, showAll = true, query = query, sortMode = state.groupSortMode)
    }
    val activeCount = activeRooms.size

    Row(Modifier.fillMaxSize()) {
    val listPaneModifier = when {
        !splitDetail -> Modifier.fillMaxSize()
        layoutPolicy?.hasVerticalSplitBounds == true -> Modifier.width(layoutPolicy.firstPaneWidthDp.dp).fillMaxHeight()
        else -> Modifier.weight(0.55f).fillMaxHeight()
    }
    PullToRefreshBox(
        isRefreshing = state.isLoadingGroups,
        onRefresh = { dispatch(AppAction.RefreshGroups) },
        modifier = listPaneModifier,
    ) {
        Column(Modifier.fillMaxSize()) {
            // 1. Compact iOS-style Search Bar + WS Monitor status + Subscription badge + Admin Create
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(com.nrlptt.pttapp.ui.theme.NrlCard)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = NrlSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                stringResource(R.string.s_27671e419af833fc),
                                color = NrlSecondary.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = com.nrlptt.pttapp.ui.theme.NrlText, fontSize = 13.sp),
                            cursorBrush = SolidColor(NrlBlue),
                            modifier = Modifier.fillMaxWidth().testTag("room-search"),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = null,
                            tint = NrlSecondary,
                            modifier = Modifier.size(16.dp).clickable { query = "" },
                        )
                    }
                }

                // WS Monitor status indicator
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(if (state.monitorConnected) NrlOnlineDotGreen else NrlSecondary.copy(alpha = 0.5f)),
                    )
                    Text(
                        if (state.monitorConnected) "监听中" else "未连接",
                        fontSize = 11.sp,
                        color = NrlSecondary,
                    )
                }

                if (state.monitoredRoomIds.isNotEmpty()) {
                    Text(
                        "已订阅 ${state.monitoredRoomIds.size}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = NrlMonitorTint,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NrlMonitorTint.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }

                if (state.isAdmin) {
                    IconButton(
                        onClick = { showCreate = true },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.AddCircle, stringResource(R.string.s_864027a01a9b417e), tint = NrlBlue, modifier = Modifier.size(30.dp))
                    }
                }
            }

            // 2. iOS-style Segmented Tab Bar (活跃群组 / 全部群组) + Sort Capsule (on All tab)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(com.nrlptt.pttapp.ui.theme.NrlElevated)
                        .padding(2.dp),
                ) {
                    SegmentedTabButton(
                        label = if (activeCount > 0) "${stringResource(R.string.s_d351edc56e57c087)} ($activeCount)" else stringResource(R.string.s_d351edc56e57c087),
                        selected = !showAll,
                        onClick = { showAll = false },
                        modifier = Modifier.weight(1f).testTag("active-rooms-tab"),
                    )
                    SegmentedTabButton(
                        label = stringResource(R.string.s_cab73196ffc540a8),
                        selected = showAll,
                        onClick = { showAll = true },
                        modifier = Modifier.weight(1f).testTag("all-rooms-tab"),
                    )
                }
                if (showAll) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(NrlBlue.copy(alpha = 0.11f))
                            .clickable { dispatch(AppAction.ToggleGroupSort) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("room-sort"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            if (state.groupSortMode == GroupSortMode.BY_ID) Icons.Rounded.Tag else Icons.Rounded.History,
                            contentDescription = null,
                            tint = NrlBlue,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            if (state.groupSortMode == GroupSortMode.BY_ID) "编号排序" else stringResource(R.string.s_c1d6dc3260291a40),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = NrlBlue,
                        )
                    }
                }
            }

            if (state.isLoadingGroups) LinearProgressIndicator(Modifier.fillMaxWidth())

            // 3. Content Grid
            when {
                !state.isLoggedIn && !state.isGuestMode -> {
                    EmptyConnectionState(
                        title = stringResource(R.string.s_22fffa2023f1a7cc),
                        subtitle = stringResource(R.string.s_2f9837e8044934c6),
                        actionLabel = stringResource(R.string.s_1e2df9c3075ae9e4),
                        onAction = onLogin,
                    )
                }
                !showAll -> {
                    if (activeRooms.isEmpty()) {
                        Column(Modifier.fillMaxSize()) {
                            if (state.isGuestMode) {
                                GuestModeBanner(onLogin, Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                            }
                            EmptyActiveRoomsState()
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 165.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (state.isGuestMode) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    GuestModeBanner(onLogin)
                                }
                            }
                            items(activeRooms.distinctBy { it.id }, key = { it.id }) { group ->
                                CompactActiveGroupCard(
                                    group = group,
                                    isLive = group.id in state.liveSpeakingRoomIds,
                                    isSelected = state.currentGroup?.id == group.id,
                                    isMonitoring = group.id in state.monitoredRoomIds,
                                    canMonitor = state.isGuestMode || state.monitorableRoomIds.isEmpty() || group.id in state.monitorableRoomIds,
                                    isGuest = state.isGuestMode,
                                    onMonitor = { dispatch(AppAction.ToggleMonitorRoom(group)) },
                                    onJoin = {
                                        if (state.isGuestMode) onLogin()
                                        else dispatch(AppAction.JoinGroup(group))
                                    },
                                    onOpenDetail = {
                                        if (state.isGuestMode) onLogin()
                                        else {
                                            detail = group
                                            dispatch(AppAction.LoadGroupDetail(group))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                else -> {
                    if (allRooms.isEmpty()) {
                        Column(Modifier.fillMaxSize()) {
                            if (state.isGuestMode) {
                                GuestModeBanner(onLogin, Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                            }
                            EmptyConnectionState(
                                title = stringResource(R.string.s_4cfa8170894bfa8f),
                                subtitle = if (state.isGuestMode) stringResource(R.string.s_a52415c3cd972cbe) else stringResource(R.string.s_35126e12224e881f),
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 165.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (state.isGuestMode) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    GuestModeBanner(onLogin)
                                }
                            }
                            items(allRooms.distinctBy { it.id }, key = { it.id }) { group ->
                                val isSelected = state.currentGroup?.id == group.id
                                val isMonitoring = group.id in state.monitoredRoomIds
                                val isSpeaking = group.id in state.liveSpeakingRoomIds || (group.isActive && group.lastSpeaker.isNotBlank())
                                val canMonitor = state.isGuestMode || state.monitorableRoomIds.isEmpty() || group.id in state.monitorableRoomIds
                                if (group.isConference || group.isSfu) {
                                    ConferenceGroupGridCard(
                                        group = group,
                                        isSelected = isSelected,
                                        isMonitoring = isMonitoring,
                                        isSpeaking = isSpeaking,
                                        canMonitor = canMonitor,
                                        onMonitor = { dispatch(AppAction.ToggleMonitorRoom(group)) },
                                        onEnterConference = {
                                            if (state.isGuestMode) onLogin()
                                            else {
                                                if (!isSelected) dispatch(AppAction.JoinGroup(group))
                                                dispatch(AppAction.SelectTab(AppTab.VOICE))
                                            }
                                        },
                                        onOpenDetail = {
                                            if (state.isGuestMode) onLogin()
                                            else {
                                                detail = group
                                                dispatch(AppAction.LoadGroupDetail(group))
                                            }
                                        },
                                    )
                                } else {
                                    NormalGroupGridCard(
                                        group = group,
                                        isSelected = isSelected,
                                        isMonitoring = isMonitoring,
                                        isSpeaking = isSpeaking,
                                        canMonitor = canMonitor,
                                        onMonitor = { dispatch(AppAction.ToggleMonitorRoom(group)) },
                                        onJoin = {
                                            if (state.isGuestMode) onLogin()
                                            else dispatch(AppAction.JoinGroup(group))
                                        },
                                        onOpenDetail = {
                                            if (state.isGuestMode) onLogin()
                                            else {
                                                detail = group
                                                dispatch(AppAction.LoadGroupDetail(group))
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (splitDetail && detail != null) {
        val rightModifier = if (layoutPolicy?.hasVerticalSplitBounds == true) {
            Modifier.width(layoutPolicy.secondPaneWidthDp.dp).fillMaxHeight()
        } else {
            Modifier.weight(0.45f).fillMaxHeight()
        }
        Spacer(Modifier.width((layoutPolicy?.hingeGapDp ?: 12).dp))
        Box(rightModifier) {
            GroupDetailScreen(state, detail!!, dispatch) { detail = null }
        }
    }
    }
    if (showCreate) CreateGroupDialog(
        onDismiss = { showCreate = false },
        onCreate = { name, type, note -> dispatch(AppAction.CreateGroup(name, type, note)); showCreate = false },
    )
}

@Composable
private fun SegmentedTabButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .then(if (selected) Modifier.shadow(1.dp, RoundedCornerShape(8.dp)).background(com.nrlptt.pttapp.ui.theme.NrlCard) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) com.nrlptt.pttapp.ui.theme.NrlText else NrlSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GuestModeBanner(onLogin: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = com.nrlptt.pttapp.ui.theme.NrlCard,
        shadowElevation = 1.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("免登录通联模式", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                "不登录即可心跳通联与收听公共房间\n切换房间、管理设备需登录",
                fontSize = 12.sp,
                color = NrlSecondary,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onLogin, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                Text("登录管理账号", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun EmptyActiveRoomsState() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.GraphicEq, null, tint = NrlSecondary.copy(alpha = 0.45f), modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text("当前暂无活跃群组", color = NrlSecondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Text(
            "有友台讲话时会在此实时显示，讲话结束后保留数秒",
            color = NrlSecondary.copy(alpha = 0.75f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CompactActiveGroupCard(
    group: PttGroup,
    isLive: Boolean,
    isSelected: Boolean,
    isMonitoring: Boolean,
    canMonitor: Boolean,
    isGuest: Boolean,
    onMonitor: () -> Unit,
    onJoin: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val accent = groupColor(group)
    val speaker = group.lastSpeaker.ifBlank { "通话中" }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(1.dp, shape)
            .clip(shape)
            .background(com.nrlptt.pttapp.ui.theme.NrlCard)
            .background((if (isLive) NrlRed else accent).copy(alpha = if (isLive) 0.08f else 0.05f))
            .border(
                width = if (isLive) 1.5.dp else 1.dp,
                color = if (isLive) NrlRed.copy(alpha = 0.45f) else accent.copy(alpha = 0.22f),
                shape = shape,
            )
            .clickable(onClick = onOpenDetail)
            .testTag("room-detail-${group.id}")
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier.size(6.dp).clip(CircleShape)
                        .background(if (isLive) NrlRed else NrlOrange.copy(alpha = 0.65f)),
                )
                Text(
                    group.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text("#${group.id}", fontSize = 10.sp, color = NrlSecondary)
            }
            Text(
                speaker,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (isLive) NrlRed else NrlSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canMonitor) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isMonitoring) NrlMonitorTint else NrlMonitorTint.copy(alpha = 0.12f))
                        .clickable(onClick = onMonitor)
                        .testTag("monitor-room-${group.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Hearing,
                        contentDescription = stringResource(R.string.s_fa2d7421faed0413),
                        tint = if (isMonitoring) Color.White else NrlMonitorTint,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (isSelected && !isGuest) accent else accent.copy(alpha = 0.14f))
                    .clickable(enabled = !isSelected || isGuest, onClick = onJoin),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isSelected && !isGuest) Icons.Rounded.Check else Icons.Rounded.Login,
                    contentDescription = null,
                    tint = if (isSelected && !isGuest) Color.White else accent,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NormalGroupGridCard(
    group: PttGroup,
    isSelected: Boolean,
    isMonitoring: Boolean,
    isSpeaking: Boolean,
    canMonitor: Boolean,
    onMonitor: () -> Unit,
    onJoin: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val accent = groupColor(group)
    val shape = RoundedCornerShape(14.dp)
    val glowAlpha = if (isSpeaking) {
        val transition = rememberInfiniteTransition(label = "speaking-glow-${group.id}")
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "glow-alpha",
        ).value
    } else 0f

    val borderColor = when {
        isSpeaking -> accent.copy(alpha = glowAlpha)
        isSelected -> accent
        isMonitoring -> NrlMonitorTint
        else -> accent.copy(alpha = 0.18f)
    }
    val borderWidth = when {
        isSpeaking -> 2.5.dp
        isSelected || isMonitoring -> 2.dp
        else -> 1.dp
    }

    Column(
        Modifier
            .fillMaxWidth()
            .shadow(1.dp, shape)
            .clip(shape)
            .background(com.nrlptt.pttapp.ui.theme.NrlCard)
            .background(accent.copy(alpha = if (group.onlineCount > 0) 0.11f else 0.05f))
            .border(borderWidth, borderColor, shape)
            .combinedClickable(onClick = onOpenDetail, onLongClick = onJoin)
            .testTag("room-detail-${group.id}")
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Row 1: Type Icon (left) + #ID (center) + online/total (right)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(groupTypeIcon(group), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                "#${group.id}",
                fontSize = 11.sp,
                color = NrlSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier.size(5.dp).clip(CircleShape)
                        .background(if (group.onlineCount > 0) NrlOnlineDotGreen else NrlSecondary.copy(alpha = 0.5f)),
                )
                Text(
                    "${group.onlineCount}/${group.deviceCount}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = NrlSecondary,
                )
            }
        }

        // Row 2: Room name centered, 1 line
        Text(
            group.name.ifBlank { "房间 ${group.id}" },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        // Row 3: Speaker callsign (bold red monospace) or "空闲" placeholder
        if (isSpeaking && group.lastSpeaker.isNotBlank()) {
            Text(
                group.lastSpeaker,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = NrlRed,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                "空闲",
                fontSize = 11.sp,
                color = NrlSecondary.copy(alpha = 0.6f),
            )
        }

        // Row 4: Monitor + Join pill buttons
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canMonitor) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isMonitoring) NrlMonitorTint else NrlMonitorTint.copy(alpha = 0.12f))
                        .clickable(onClick = onMonitor)
                        .testTag("monitor-room-${group.id}")
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        Icons.Rounded.Hearing,
                        contentDescription = stringResource(R.string.s_fa2d7421faed0413),
                        tint = if (isMonitoring) Color.White else NrlMonitorTint,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        if (isMonitoring) "收听中" else "收听",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isMonitoring) Color.White else NrlMonitorTint,
                        maxLines = 1,
                    )
                }
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) accent else accent.copy(alpha = 0.13f))
                    .border(
                        width = if (isSelected) 0.dp else 0.8.dp,
                        color = if (isSelected) Color.Transparent else accent.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable(enabled = !isSelected, onClick = onJoin)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    if (isSelected) Icons.Rounded.Check else Icons.Rounded.Login,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else accent,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    if (isSelected) "当前" else "加入",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) Color.White else accent,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConferenceGroupGridCard(
    group: PttGroup,
    isSelected: Boolean,
    isMonitoring: Boolean,
    isSpeaking: Boolean,
    canMonitor: Boolean,
    onMonitor: () -> Unit,
    onEnterConference: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val accent = groupColor(group)
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(1.dp, shape)
            .clip(shape)
            .background(com.nrlptt.pttapp.ui.theme.NrlCard)
            .background(accent.copy(alpha = if (isSelected) 0.18f else 0.08f))
            .border(if (isSelected) 2.dp else 1.dp, if (isSelected) accent else accent.copy(alpha = 0.28f), shape)
            .combinedClickable(onClick = onOpenDetail, onLongClick = onEnterConference)
            .testTag("room-detail-${group.id}")
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Rounded.Groups, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        Text(
            group.name.ifBlank { "会议室 ${group.id}" },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(NrlRed))
            Text(if (group.isSfu) "全双工 SFU" else "会议模式", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = NrlRed)
        }
        Text("在线: ${group.onlineCount} 人", fontSize = 11.sp, color = NrlSecondary)
        if (isSpeaking && group.lastSpeaker.isNotBlank()) {
            Text(group.lastSpeaker, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NrlRed, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canMonitor) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isMonitoring) NrlMonitorTint else NrlMonitorTint.copy(alpha = 0.12f))
                        .clickable(onClick = onMonitor)
                        .testTag("monitor-room-${group.id}")
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(Icons.Rounded.Hearing, null, tint = if (isMonitoring) Color.White else NrlMonitorTint, modifier = Modifier.size(12.dp))
                    Text(if (isMonitoring) "收听中" else "收听", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (isMonitoring) Color.White else NrlMonitorTint)
                }
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .clickable(onClick = onEnterConference)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("进入", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Icon(Icons.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

internal fun groupColor(group: PttGroup) = when (group.type) {
    0 -> Color(0xFF299E5C)   // 公共房间（沉稳绿）
    1 -> Color(0xFFE07524)   // 中继互联（暖橙）
    2 -> Color(0xFF1F8F9E)   // 设备互联（青蓝）
    3 -> Color(0xFF6B7887)   // 守听（石板灰）
    4 -> Color(0xFFD14780)   // 数模互联（玫瑰粉）
    5 -> Color(0xFFC28A0F)   // 俱乐部（琥珀金）
    6 -> Color(0xFF1A8FC7)   // 车友会（天青）
    7 -> Color(0xFF5957CC)   // 会议组（靛蓝）
    8 -> Color(0xFF737A8A)   // 私人房间（中性灰）
    10 -> Color(0xFF9452C7)  // 全双工 SFU（紫罗兰）
    100 -> Color(0xFF2E7AD6) // 其他（沉稳蓝）
    else -> Color(0xFF737A8A)
}

internal fun groupTypeIcon(group: PttGroup): ImageVector = when (group.type) {
    0 -> Icons.Rounded.Public
    1 -> Icons.Rounded.SettingsInputAntenna
    2 -> Icons.Rounded.Link
    3 -> Icons.Rounded.Hearing
    4 -> Icons.Rounded.Sensors
    5 -> Icons.Rounded.Groups
    6 -> Icons.Rounded.DirectionsCar
    7 -> Icons.Rounded.Groups
    8 -> Icons.Rounded.Lock
    10 -> Icons.Rounded.GraphicEq
    else -> Icons.Rounded.Radio
}

internal fun groupTypeName(type: Int): String = when (type) {
    0 -> "公共房间"
    1 -> "中继互联"
    2 -> "设备互联"
    3 -> "守听"
    4 -> "数模互联"
    5 -> "俱乐部"
    6 -> "车友会"
    7 -> "会议组"
    8 -> "私人房间"
    10 -> "全双工 SFU"
    100 -> "其他"
    else -> "群组"
}

@Composable
private fun EmptyConnectionState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Groups, null, tint = NrlSecondary.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, color = NrlSecondary, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = NrlSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun GroupDetailScreen(state: AppUiState, group: PttGroup, dispatch: (AppAction) -> Unit, onBack: () -> Unit) {
    var query by remember(group.id) { mutableStateOf("") }
    var onlineOnly by remember(group.id) { mutableStateOf(false) }
    var showEdit by remember(group.id) { mutableStateOf(false) }
    var showDelete by remember(group.id) { mutableStateOf(false) }
    var atDevice by remember(group.id) { mutableStateOf<PttDevice?>(null) }
    val current = state.groups.firstOrNull { it.id == group.id } ?: group
    val devices = RoomListReducer.devices(state.devices, query, onlineOnly)
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("room-detail-back")) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.s_df53bb702b615c68)) }
            Column(Modifier.weight(1f)) {
                Text(current.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.s_27564659d0d38477, current.id, current.type, current.onlineCount), color = NrlSecondary, fontSize = 12.sp)
            }
            IconButton(onClick = { dispatch(AppAction.LoadGroupDetail(current)) }) {
                Icon(Icons.Rounded.Refresh, stringResource(R.string.s_3e73fa60b9ec5ecd))
            }
            if (state.isAdmin) {
                IconButton(onClick = { showEdit = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.s_051836569928a9f9)) }
                IconButton(onClick = { showDelete = true }) { Icon(Icons.Rounded.Delete, stringResource(R.string.s_2f9daa828907b93f)) }
            }
        }
        if (current.note.isNotBlank()) Text(current.note, color = NrlSecondary)
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().testTag("device-search"),
            placeholder = { Text(stringResource(R.string.s_cef10b5f9f36cbad)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = onlineOnly, onClick = { onlineOnly = !onlineOnly }, modifier = Modifier.testTag("online-devices-filter"), label = { Text(stringResource(R.string.s_ed5bd5b55c99c9b5)) })
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.s_9ee45fa930821693), color = NrlSecondary, fontSize = 12.sp)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (devices.isEmpty()) item {
                Text(stringResource(if (query.isBlank() && !onlineOnly) R.string.s_d416fac04e8a6441 else R.string.s_c736c34aae314af6), color = NrlSecondary, modifier = Modifier.padding(20.dp))
            }
            items(devices.distinctBy { "${it.id}-${it.callsign}-${it.ssid}" }, key = { "${it.id}-${it.callsign}-${it.ssid}" }) { device ->
                val identity = "${device.callsign}-${device.ssid}"
                val canManage = state.isAdmin || state.myDevices.any { it.callsign == device.callsign && it.ssid == device.ssid }
                NrlCard {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (device.isOnline) NrlGreen else NrlSecondary))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(identity, fontWeight = FontWeight.SemiBold)
                                Text(listOf(device.name, device.model, device.qth).filter(String::isNotBlank).joinToString(" · "), color = NrlSecondary, fontSize = 11.sp)
                            }
                            if (canManage) {
                                TextButton(onClick = { dispatch(AppAction.SetDeviceMute(device, current.id, true, !device.muteReceive)) }) {
                                    Text(stringResource(if (device.muteReceive) R.string.s_b7bafa601d0525ce else R.string.s_df315fac2b24e378), fontSize = 10.sp)
                                }
                                TextButton(onClick = { dispatch(AppAction.SetDeviceMute(device, current.id, false, !device.muteTransmit)) }) {
                                    Text(stringResource(if (device.muteTransmit) R.string.s_544f4cceb0c8983e else R.string.s_31675e333efd7a65), fontSize = 10.sp)
                                }
                                TextButton(onClick = { atDevice = device }) { Text(stringResource(R.string.s_5102d91a55ee754a), fontSize = 11.sp) }
                            }
                        }
                        state.deviceAtReplies[identity]?.let { reply -> Text(reply, color = NrlSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                    }
                }
            }
            if (state.myDevices.isNotEmpty()) item {
                Text(stringResource(R.string.s_0542b7f63404edef), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            }
            items(state.myDevices.distinctBy { "${it.id}-${it.callsign}-${it.ssid}" }, key = { "mine-${it.id}-${it.callsign}-${it.ssid}" }) { device ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${device.callsign}-${device.ssid}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { dispatch(AppAction.JoinDeviceToGroup(device, current)) }) { Text(stringResource(R.string.s_451755e3831fa39e)) }
                }
            }
        }
        if (state.isLoggedIn) Button(
            onClick = { dispatch(AppAction.JoinGroup(current)); onBack() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.currentGroup?.id == current.id) stringResource(R.string.s_aefd113a6aa4263a) else stringResource(R.string.s_35013104cd00dab7))
        }
    }
    if (showEdit) CreateGroupDialog(
        onDismiss = { showEdit = false },
        onCreate = { name, type, note -> dispatch(AppAction.UpdateGroup(current, name, type, note)); showEdit = false },
        existing = current,
    )
    if (showDelete) AlertDialog(
        onDismissRequest = { showDelete = false },
        title = { Text(stringResource(R.string.s_39dc22ae05f9eb06)) },
        text = { Text(current.name) },
        confirmButton = {
            TextButton(onClick = { dispatch(AppAction.DeleteGroup(current)); showDelete = false; onBack() }) { Text(stringResource(R.string.s_2f9daa828907b93f)) }
        },
        dismissButton = { TextButton(onClick = { showDelete = false }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
    atDevice?.let { device ->
        val identity = "${device.callsign}-${device.ssid}"
        AtConsoleDialog(
            title = "$identity · ${stringResource(R.string.s_46294a3810f11312)}",
            reply = state.deviceAtReplies[identity].orEmpty(),
            history = state.deviceAtHistories[identity].orEmpty(),
            ownDevice = state.myDevices.any { it.callsign == device.callsign && it.ssid == device.ssid },
            onDismiss = { atDevice = null },
            onSend = { dispatch(AppAction.SendDeviceAt(device, it)) },
        )
    }
}

@Composable
private fun CreateGroupDialog(onDismiss: () -> Unit, onCreate: (String, Int, String) -> Unit, existing: PttGroup? = null) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var note by remember(existing?.id) { mutableStateOf(existing?.note.orEmpty()) }
    var type by remember(existing?.id) { mutableIntStateOf(existing?.type ?: 0) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(if (existing == null) R.string.s_864027a01a9b417e else R.string.s_62812613e58bcca6)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.s_7f7f88883c30b3d1)) }, singleLine = true)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text(stringResource(R.string.s_54b05ff7bf7095ea)) })
                Row {
                    listOf(0 to stringResource(R.string.s_0db9a7e32c5c9754), 7 to stringResource(R.string.s_63d30f1a037d0771), 10 to stringResource(R.string.s_429b489b39b08fa2)).forEach { (value, label) ->
                        FilterChip(selected = type == value, onClick = { type = value }, label = { Text(label) }, modifier = Modifier.padding(end = 5.dp))
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onCreate(name, type, note) }, enabled = name.isNotBlank()) { Text(stringResource(if (existing == null) R.string.s_5d1facc48db5e116 else R.string.s_a3030bf8f16dc63c)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@Composable
private fun DmrConnectionScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var editingSlot by remember { mutableStateOf<Int?>(null) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(Modifier.fillMaxHeight().widthIn(max = 780.dp).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            NrlCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(stringResource(R.string.s_54d148c5f9cff2ff), Icons.Rounded.Public) { StatusChip(connectionLabel(state.connectionStatus), state.connectionStatus == ConnectionStatus.CONNECTED) }
                    Text(state.dmr.networkName, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(state.dmr.serverAddress, color = NrlSecondary, fontFamily = FontFamily.Monospace)
                    ConnectionRow(stringResource(R.string.s_572b3d6a0be95328), "${state.dmr.callsign} · ${state.dmr.dmrId}")
                    ConnectionRow(stringResource(R.string.s_635e49d555cbe9d7), "TS${state.dmr.slot} · ${state.dmr.currentTalkgroupInfo.displayName}")
                    ConnectionRow(stringResource(R.string.s_ff685830fc1e3e71), "CC ${state.dmr.colorCode}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { dispatch(if (state.connectionStatus == ConnectionStatus.CONNECTED) AppAction.Disconnect else AppAction.Connect) }, enabled = state.dmr.isConfigured) {
                            Text(if (state.connectionStatus == ConnectionStatus.CONNECTED) stringResource(R.string.s_a33f3804768e68ee) else stringResource(R.string.s_7fdbfbf724e1a59f))
                        }
                        OutlinedButton(onClick = { dispatch(AppAction.SetDmrSlot(if (state.dmr.slot == 1) 2 else 1)) }) { Text(stringResource(R.string.s_e84c1aa3b5171f04)) }
                    }
                    if (!state.dmr.isConfigured) Text(stringResource(R.string.s_cde3b8daefe91ae8), color = NrlOrange, fontSize = 12.sp)
                }
            }
        }
        item {
            NrlCard {
                Column(Modifier.padding(16.dp)) {
                    SectionHeader(stringResource(R.string.s_fd37f9fa92da7ad7), Icons.Rounded.History)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { editingSlot = 1 }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { ConnectionRow("TS1", state.dmr.talkgroupInfo(1).displayName) }
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { editingSlot = 2 }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { ConnectionRow("TS2", state.dmr.talkgroupInfo(2).displayName) }
                    }
                    ConnectionRow(stringResource(R.string.s_9b44a4647a75e4fa), if (state.dmr.dualSlotMonitor) stringResource(R.string.s_8690043482770e57) else stringResource(R.string.s_6744b4c6a9aa0038))
                }
            }
        }
    }
    }
    editingSlot?.let { slot ->
        com.nrlptt.pttapp.ui.components.DmrTalkgroupPickerSheet(
            config = state.dmr,
            slot = slot,
            onDismiss = { editingSlot = null },
            onDispatch = dispatch,
        )
    }
}

@Composable
private fun FmoConnectionScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var tab by remember { mutableStateOf(0) } // 0 = servers, 1 = users
    var serverQuery by remember { mutableStateOf("") }
    var serverSort by remember { mutableStateOf(0) } // 0 = recent, 1 = online
    var userQuery by remember { mutableStateOf("") }
    var userSort by remember { mutableStateOf(0) } // 0 = recent, 1 = callsign
    var showUntrusted by remember { mutableStateOf(false) }
    var showJoinHelp by remember { mutableStateOf(false) }
    var copiedCmd by remember { mutableStateOf<String?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    fun probeOf(server: com.nrlptt.pttapp.model.FmoServer) =
        state.fmoServerProbeStates[server.id] ?: com.nrlptt.pttapp.model.FmoServerProbeStatus("unknown")

    val filteredServers = remember(state.fmoServers, serverQuery, serverSort) {
        val needle = serverQuery.trim().lowercase()
        val matched = if (needle.isEmpty()) state.fmoServers else state.fmoServers.filter {
            it.name.lowercase().contains(needle) || it.callsign.lowercase().contains(needle) ||
                it.host.lowercase().contains(needle) || it.id.lowercase().contains(needle)
        }
        when (serverSort) {
            1 -> matched.sortedWith(compareByDescending<com.nrlptt.pttapp.model.FmoServer> { it.favorite }.thenByDescending { it.online }.thenBy { it.name })
            else -> matched.sortedWith(compareByDescending<com.nrlptt.pttapp.model.FmoServer> { it.favorite }.thenByDescending { it.lastSeen }.thenBy { it.name })
        }
    }
    val connectableServers = filteredServers.filter { probeOf(it).kind == "connectable" }
    val waitingServers = filteredServers.filter { probeOf(it).kind in setOf("unknown", "probing") }
    val failedServers = filteredServers.filter { probeOf(it).kind in setOf("untrusted", "unavailable") }

    val filteredUsers = remember(state.fmoUsers, userQuery, userSort) {
        val needle = userQuery.trim().lowercase()
        val matched = if (needle.isEmpty()) state.fmoUsers else state.fmoUsers.filter {
            it.callsign.lowercase().contains(needle) ||
                it.uid?.toString()?.contains(needle) == true ||
                it.name.lowercase().contains(needle) ||
                it.country.lowercase().contains(needle) ||
                it.rig.lowercase().contains(needle) ||
                it.antenna.lowercase().contains(needle) ||
                it.comment.lowercase().contains(needle) ||
                it.statusText.lowercase().contains(needle)
        }
        when (userSort) {
            1 -> matched.sortedBy { it.callsign }
            else -> matched.sortedByDescending { it.lastSeen }
        }
    }

    val mqttActive = state.connectionStatus == ConnectionStatus.CONNECTED || state.connectionStatus == ConnectionStatus.CONNECTING

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(Modifier.fillMaxHeight().widthIn(max = 780.dp).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            NrlCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(stringResource(R.string.s_b8f945ea49ff3774), Icons.Rounded.Cloud)
                    ConnectionRow(stringResource(R.string.s_ad57403d472b897b), state.fmoAprsReaderState)
                    ConnectionRow(
                        stringResource(R.string.s_ac845d37e98d29eb),
                        if (state.fmoHasValidCertificate) state.fmoAprsUplinkState else "只读模式",
                    )
                    state.fmoAprsReaderError?.takeIf { it.isNotBlank() }?.let { err ->
                        Text("接收断开：$err", color = NrlOrange, fontSize = 11.sp)
                    }
                    state.fmoAprsUplinkError?.takeIf { it.isNotBlank() }?.let { err ->
                        Text("上行断开：$err", color = NrlOrange, fontSize = 11.sp)
                    }
                    ConnectionRow("MQTT", if (state.fmoMqttDetail.isNotBlank()) "${state.fmoMqttState} · ${state.fmoMqttDetail}" else state.fmoMqttState)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { dispatch(AppAction.RefreshFmoAprs) }, modifier = Modifier.weight(1f)) {
                            Text("刷新 / 重连 APRS", maxLines = 1, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { dispatch(AppAction.ToggleFmoMqtt) },
                            modifier = Modifier.weight(1f),
                            enabled = mqttActive || (state.fmoHasValidCertificate && state.fmoServer.uid > 0 && state.fmoServer.fingerprint.isNotBlank()),
                        ) {
                            Text(if (mqttActive) "断开 MQTT" else "连接 MQTT", maxLines = 1, fontSize = 12.sp)
                        }
                    }
                    if (!state.fmoHasValidCertificate) {
                        Text("当前为 N0CALL 只读 APRS 发现模式；连接 MQTT 语音与验证服务器证书需先在 FMO 设置中导入四证。", color = NrlSecondary, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    label = { Text("服务器 (${state.fmoServers.size})") },
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    label = { Text("用户 (${state.fmoUsers.size})") },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (tab == 0) {
            item {
                NrlCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable { showJoinHelp = !showJoinHelp },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("验证失败？服务器管理员一键接入", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NrlBlue, modifier = Modifier.weight(1f))
                            Icon(if (showJoinHelp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = NrlBlue, modifier = Modifier.size(18.dp))
                        }
                        if (showJoinHelp) {
                            Text("对于验证不通过的服务器，管理员可执行以下脚本接入 hamptt 信任体系，完成后等待服务器重新广播证书。", color = NrlSecondary, fontSize = 11.sp)
                            val unixCmd = "curl -fsSL https://www.hamptt.com/scripts/add-root.sh | bash -s -- --preset hamptt"
                            val winCmd = "powershell -ExecutionPolicy Bypass -Command \"\$env:SAS_ROOT_PRESET='hamptt'; irm https://www.hamptt.com/scripts/add-root.ps1 | iex\""
                            listOf("Linux / macOS" to unixCmd, "Windows" to winCmd).forEach { (title, cmd) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    TextButton(onClick = {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(cmd))
                                        copiedCmd = title
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (copiedCmd == title) "已复制" else "复制", fontSize = 11.sp)
                                    }
                                }
                                Text(cmd, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = NrlSecondary)
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = serverQuery,
                    onValueChange = { serverQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索名称、呼号或地址") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = serverSort == 0, onClick = { serverSort = 0 }, label = { Text("最近接收") })
                    FilterChip(selected = serverSort == 1, onClick = { serverSort = 1 }, label = { Text("在线人数") })
                }
            }
            if (filteredServers.isEmpty()) {
                item {
                    Text(
                        if (state.fmoServers.isEmpty()) "正在通过 APRS 持续收集 STATION 服务器" else "没有匹配的服务器",
                        color = NrlSecondary, fontSize = 13.sp, modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                if (connectableServers.isNotEmpty()) {
                    item { Text("可连接 (${connectableServers.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NrlGreen) }
                    items(connectableServers.distinctBy { it.id }, key = { "ok-${it.id}" }) { server ->
                        FmoServerCardRow(server, server.id == state.fmoServer.id, probeOf(server), state.fmoHasValidCertificate, dispatch)
                    }
                }
                if (waitingServers.isNotEmpty()) {
                    item { Text("待验证 (${waitingServers.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NrlSecondary) }
                    items(waitingServers.distinctBy { it.id }, key = { "wait-${it.id}" }) { server ->
                        FmoServerCardRow(server, server.id == state.fmoServer.id, probeOf(server), state.fmoHasValidCertificate, dispatch)
                    }
                }
                if (failedServers.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { showUntrusted = !showUntrusted }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("未信任当前证书/验证失败 (${failedServers.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NrlSecondary, modifier = Modifier.weight(1f))
                            Icon(if (showUntrusted) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = NrlSecondary)
                        }
                    }
                    if (showUntrusted) {
                        items(failedServers.distinctBy { it.id }, key = { "fail-${it.id}" }) { server ->
                            FmoServerCardRow(server, server.id == state.fmoServer.id, probeOf(server), state.fmoHasValidCertificate, dispatch)
                        }
                    }
                }
            }
        } else {
            item {
                OutlinedTextField(
                    value = userQuery,
                    onValueChange = { userQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索呼号、UID 或电台") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = userSort == 0, onClick = { userSort = 0 }, label = { Text("最近接收") })
                    FilterChip(selected = userSort == 1, onClick = { userSort = 1 }, label = { Text("呼号") })
                }
            }
            if (filteredUsers.isEmpty()) {
                item {
                    Text(
                        if (state.fmoUsers.isEmpty()) "等待 APRS 用户信标" else "没有匹配的用户",
                        color = NrlSecondary, fontSize = 13.sp, modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                items(filteredUsers.distinctBy { it.callsign }, key = { it.callsign }) { user ->
                    val ageMs = if (user.lastSeen > 0L) (System.currentTimeMillis() - user.lastSeen).coerceAtLeast(0L) else Long.MAX_VALUE
                    val (freshLabel, freshColor) = when {
                        ageMs <= 15L * 60_000L -> "在线" to NrlGreen
                        ageMs <= 30L * 60_000L -> "活跃" to NrlBlue
                        else -> "缓存" to NrlSecondary
                    }
                    NrlCard {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Person, null, tint = freshColor)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(user.callsign, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        freshLabel,
                                        fontSize = 10.sp,
                                        color = freshColor,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(freshColor.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                                val meta = buildList {
                                    user.uid?.let { add("UID $it") }
                                    if (user.rig.isNotBlank()) add(user.rig)
                                    if (user.antenna.isNotBlank()) add("天线 ${user.antenna}")
                                    if (user.subtype.isNotBlank() && user.rig.isBlank()) add(user.subtype)
                                }.joinToString(" · ")
                                if (meta.isNotBlank()) Text(meta, color = NrlSecondary, fontSize = 12.sp)
                                val extra = buildList {
                                    if (user.locationSummary.isNotBlank()) add(user.locationSummary)
                                    val note = user.comment.ifBlank { user.statusText }
                                    if (note.isNotBlank() && note != user.name) add(note)
                                }.joinToString(" · ")
                                if (extra.isNotBlank()) Text(extra, color = NrlSecondary, fontSize = 11.sp, maxLines = 2)
                                if (user.lastSeen > 0) Text("最近接收 ${formatAprsTime(user.lastSeen)}", color = NrlSecondary, fontSize = 10.sp)
                            }
                            user.frequencyMHz?.let { freq ->
                                Text(String.format("%.4f MHz", freq), color = NrlSecondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun FmoServerCardRow(
    server: com.nrlptt.pttapp.model.FmoServer,
    selected: Boolean,
    probe: com.nrlptt.pttapp.model.FmoServerProbeStatus,
    hasValidCert: Boolean,
    dispatch: (AppAction) -> Unit,
) {
    NrlCard {
        Row(
            Modifier.fillMaxWidth().clickable { dispatch(AppAction.SelectFmoServer(server)) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(server.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
                    if (selected) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Rounded.CheckCircle, null, tint = NrlBlue, modifier = Modifier.size(16.dp))
                    }
                }
                Text("${server.callsign} · ${server.host}:${server.port}", color = NrlSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("在线 ${server.online}", color = NrlSecondary, fontSize = 11.sp)
                    Text(if (server.fingerprint.isNotBlank()) "证书就绪" else "缺少指纹", color = NrlSecondary, fontSize = 11.sp)
                    if (server.lastSeen > 0) Text("接收 ${formatAprsTime(server.lastSeen)}", color = NrlSecondary, fontSize = 11.sp)
                }
                when (probe.kind) {
                    "connectable" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = NrlGreen, modifier = Modifier.size(13.dp))
                        Text("当前证书可连接", color = NrlGreen, fontSize = 11.sp)
                    }
                    "probing" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.5.dp)
                        Text("正在验证当前证书", color = NrlSecondary, fontSize = 11.sp)
                    }
                    "untrusted" -> Text(probe.reason.ifBlank { "证书未被服务器信任" }, color = NrlRed, fontSize = 11.sp, maxLines = 2)
                    "unavailable" -> Text(probe.reason.ifBlank { "服务器不可达" }, color = NrlOrange, fontSize = 11.sp, maxLines = 2)
                    else -> {
                        val reason = when {
                            !hasValidCert -> "待验证 · 需要有效证书"
                            server.uid <= 0 || server.fingerprint.isBlank() -> "待验证 · 缺少服务器 UID 或证书指纹"
                            else -> "等待自动验证"
                        }
                        Text(reason, color = NrlSecondary, fontSize = 11.sp)
                    }
                }
            }
            if (probe.kind == "untrusted" || probe.kind == "unavailable") {
                IconButton(onClick = { dispatch(AppAction.RetryFmoServerProbe(server)) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Refresh, "重试", tint = NrlBlue, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = { dispatch(AppAction.ToggleFmoFavorite(server)) }, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (server.favorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    if (server.favorite) "取消收藏" else "收藏",
                    tint = if (server.favorite) NrlOrange else NrlSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = { dispatch(AppAction.DeleteFmoServer(server)) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Delete, "删除服务器", tint = NrlSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun formatAprsTime(epochMs: Long): String {
    val ms = if (epochMs < 10_000_000_000L) epochMs * 1000 else epochMs
    return java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(ms))
}

@Composable
private fun ConnectionRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = NrlSecondary, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun connectionLabel(status: ConnectionStatus) = when (status) {
    ConnectionStatus.DISCONNECTED -> stringResource(R.string.s_3d52574ce1500561)
    ConnectionStatus.CONNECTING -> stringResource(R.string.s_a898478be1813b95)
    ConnectionStatus.CONNECTED -> stringResource(R.string.s_5be0323e8adcaeae)
    ConnectionStatus.ERROR -> stringResource(R.string.s_5b2a3f8e6faa9f65)
}
