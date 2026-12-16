package com.nrlptt.pttapp.ui.screens

import com.nrlptt.pttapp.R
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.LocationPeer
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.location.AprsSymbolCatalog
import com.nrlptt.pttapp.location.GeoCoordinate
import com.nrlptt.pttapp.location.GeoMath
import com.nrlptt.pttapp.location.GeoViewport
import com.nrlptt.pttapp.location.LocationDisplaySettings
import com.nrlptt.pttapp.location.LocationMapType
import com.nrlptt.pttapp.location.SpatialPeerGrid
import com.nrlptt.pttapp.location.TrackPlaybackController
import com.nrlptt.pttapp.location.TrackPlaybackState
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlBorder
import com.nrlptt.pttapp.ui.theme.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlCodeBackground
import com.nrlptt.pttapp.ui.theme.NrlDivider
import com.nrlptt.pttapp.ui.theme.NrlElevated
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlText
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.ScaleBarOverlay
import org.osmdroid.views.overlay.compass.CompassOverlay
import org.osmdroid.views.overlay.compass.InternalCompassOrientationProvider

@Composable
fun LocationScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var selectedPeer by remember { mutableStateOf<LocationPeer?>(null) }
    var mapView by remember { mutableStateOf<MapView?>(null) }
    var zoomLevel by remember { mutableStateOf(11.0) }
    var viewport by remember { mutableStateOf<GeoViewport?>(null) }
    val selfPeer = state.peers.firstOrNull { it.id == "self" }
    val maxKm = state.locationSettings.maximumDistanceKm
    val peers = remember(state.peers, selfPeer, maxKm, filter, favoritesOnly, query) {
        state.peers.filter { peer ->
            val validCoords = peer.latitude.isFinite() && peer.longitude.isFinite() &&
                peer.latitude in -90.0..90.0 && peer.longitude in -180.0..180.0
            val withinDistance = peer.id == "self" || peer.favorite || maxKm == null || selfPeer == null ||
                distanceKm(selfPeer.latitude, selfPeer.longitude, peer.latitude, peer.longitude) <= maxKm
            validCoords &&
                withinDistance &&
                (filter == null || peer.networkLabel == filter) &&
                (!favoritesOnly || peer.favorite || peer.id == "self") &&
                (query.isBlank() || peer.callsign.contains(query, true))
        }
    }
    val spatialGrid = remember(peers) { SpatialPeerGrid(peers) }
    var appliedMapType by remember { mutableStateOf<LocationMapType?>(null) }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                com.nrlptt.pttapp.NrlApplication.ensureOsmdroidConfigured(context)
                MapView(context).apply {
                    setTileSource(tileSource(state.locationSettings.mapType))
                    appliedMapType = state.locationSettings.mapType
                    setMultiTouchControls(true)
                    controller.setZoom(11.0)
                    controller.setCenter(GeoPoint(32.0603, 118.7969))
                    runCatching { overlays += ScaleBarOverlay(this) }
                    runCatching {
                        overlays += CompassOverlay(context, InternalCompassOrientationProvider(context), this).apply { enableCompass() }
                    }
                    fun captureViewport(target: MapView) {
                        val bb = runCatching { target.boundingBox }.getOrNull() ?: return
                        if (bb.latNorth > bb.latSouth && bb.latNorth.isFinite() && bb.latSouth.isFinite()) {
                            val next = GeoViewport(bb.latNorth, bb.latSouth, bb.lonEast, bb.lonWest)
                            val prev = viewport
                            val latDelta = prev?.let { kotlin.math.abs(it.north - next.north) + kotlin.math.abs(it.south - next.south) } ?: Double.MAX_VALUE
                            val lonDelta = prev?.let { kotlin.math.abs(it.east - next.east) + kotlin.math.abs(it.west - next.west) } ?: Double.MAX_VALUE
                            val span = (next.north - next.south).coerceAtLeast(0.01)
                            if (prev == null || latDelta >= span * 0.08 || lonDelta >= span * 0.08) {
                                viewport = next
                            }
                        }
                    }
                    addMapListener(object : MapListener {
                        override fun onScroll(event: ScrollEvent?): Boolean {
                            captureViewport(this@apply)
                            return false
                        }
                        override fun onZoom(event: ZoomEvent?): Boolean {
                            val z = event?.zoomLevel ?: this@apply.zoomLevelDouble
                            if (kotlin.math.abs(z - zoomLevel) >= 0.2) zoomLevel = z
                            captureViewport(this@apply)
                            return false
                        }
                    })
                    post { captureViewport(this) }
                    mapView = this
                }
            },
            update = {},
        )
        androidx.compose.runtime.LaunchedEffect(mapView, state.locationSettings.mapType) {
            val map = mapView ?: return@LaunchedEffect
            if (appliedMapType != state.locationSettings.mapType) {
                map.setTileSource(tileSource(state.locationSettings.mapType))
                appliedMapType = state.locationSettings.mapType
            }
        }
        androidx.compose.runtime.LaunchedEffect(
            mapView,
            spatialGrid,
            zoomLevel,
            viewport,
            state.visibleTrackIds,
            state.tracks,
            state.locationSettings.displayMinutes,
        ) {
            val map = mapView ?: return@LaunchedEffect
            // Brief coalesce delay keeps panning/zooming smooth when APRS bursts arrive.
            kotlinx.coroutines.delay(90L)
            val currentViewport = viewport ?: runCatching {
                val bb = map.boundingBox
                if (bb.latNorth > bb.latSouth) GeoViewport(bb.latNorth, bb.latSouth, bb.lonEast, bb.lonWest) else null
            }.getOrNull()
            val paddedViewport = currentViewport?.padded(0.20)
            val visiblePeers = spatialGrid.query(paddedViewport)
            val visibleRemoteCount = visiblePeers.count { it.id != "self" }

            val removable = map.overlays.filter { it is Marker || it is Polyline || it is Polygon }
            removable.forEach { overlay -> runCatching { overlay.onDetach(map) } }
            map.overlays.removeAll(removable.toSet())
            val now = System.currentTimeMillis()
            state.visibleTrackIds.forEach { peerId ->
                val points = state.tracks[peerId].orEmpty().filter {
                    state.locationSettings.displayMinutes == 0 || now - it.timestamp <= state.locationSettings.displayMinutes * 60_000
                }.map { GeoPoint(it.latitude, it.longitude) }
                if (points.size > 1) map.overlays += Polyline().apply {
                    setPoints(points)
                    outlinePaint.color = android.graphics.Color.BLUE
                    outlinePaint.strokeWidth = 5f
                }
            }

            // Use regional heatmap clusters when zoomed out OR when too many peers crowd the current viewport.
            val useRegionalHeatmap = (zoomLevel <= 8.5 && visibleRemoteCount >= 3) || visibleRemoteCount > MAX_CALLSIGN_MARKERS_IN_VIEWPORT
            if (useRegionalHeatmap) {
                val cellDeg = when {
                    zoomLevel <= 4.5 -> 3.5
                    zoomLevel <= 6.0 -> 1.8
                    zoomLevel <= 7.2 -> 0.9
                    zoomLevel <= 8.5 -> 0.45
                    zoomLevel <= 10.5 -> 0.18
                    else -> 0.06
                }
                val baseRadiusMeters = when {
                    zoomLevel <= 4.5 -> 160_000.0
                    zoomLevel <= 6.0 -> 85_000.0
                    zoomLevel <= 7.2 -> 42_000.0
                    zoomLevel <= 8.5 -> 20_000.0
                    zoomLevel <= 10.5 -> 8_000.0
                    else -> 2_500.0
                }
                val clusters = spatialGrid.clusterInViewport(paddedViewport, cellDeg)
                clusters.forEach { cluster ->
                    val count = cluster.count
                    val center = GeoPoint(cluster.latitude, cluster.longitude)
                    val radiusScale = 1.0 + kotlin.math.ln(count.toDouble() + 1.0) * 0.45
                    val outerRadius = baseRadiusMeters * radiusScale
                    val (r, g, b) = when {
                        count >= 20 -> Triple(220, 38, 38)
                        count >= 8 -> Triple(249, 115, 22)
                        count >= 3 -> Triple(245, 158, 11)
                        else -> Triple(34, 197, 94)
                    }
                    // Outer soft heat halo
                    map.overlays += Polygon().apply {
                        points = Polygon.pointsAsCircle(center, outerRadius)
                        fillPaint.color = android.graphics.Color.argb(55, r, g, b)
                        outlinePaint.color = android.graphics.Color.TRANSPARENT
                    }
                    // Inner hotter core
                    map.overlays += Polygon().apply {
                        points = Polygon.pointsAsCircle(center, outerRadius * 0.55)
                        fillPaint.color = android.graphics.Color.argb(95, r, g, b)
                        outlinePaint.color = android.graphics.Color.TRANSPARENT
                    }
                    // Cluster count badge
                    map.overlays += Marker(map).apply {
                        position = center
                        title = "该区域共 $count 台设备"
                        icon = createClusterHeatDrawable(context, count, android.graphics.Color.rgb(r, g, b))
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        setOnMarkerClickListener { _, _ ->
                            map.controller.animateTo(center)
                            map.controller.setZoom((zoomLevel + 2.5).coerceAtMost(14.0))
                            true
                        }
                    }
                }
                // Always keep self marker visible on top
                selfPeer?.let { self ->
                    map.overlays += Marker(map).apply {
                        position = GeoPoint(self.latitude, self.longitude)
                        title = self.callsign
                        icon = createCallsignMarkerDrawable(context, self, now)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        setOnMarkerClickListener { _, _ -> selectedPeer = self; true }
                    }
                }
            } else {
                // Only render callsign markers that are actually inside the padded viewport.
                visiblePeers.forEach { peer ->
                    val marker = Marker(map).apply {
                        position = GeoPoint(peer.latitude, peer.longitude)
                        title = peer.callsign
                        snippet = "${peer.networkLabel} · ${peer.comment}"
                        icon = createCallsignMarkerDrawable(context, peer, now)
                        alpha = when {
                            peer.id == "self" || peer.favorite || now - peer.lastSeen <= 15 * 60_000 -> 1f
                            now - peer.lastSeen <= 30 * 60_000 -> 0.85f
                            else -> 0.65f
                        }
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        setOnMarkerClickListener { _, _ -> selectedPeer = peer; true }
                    }
                    map.overlays += marker
                }
            }
            map.invalidate()
        }
        val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, mapView) {
            val map = mapView
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> runCatching { map?.onResume() }
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> runCatching { map?.onPause() }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            runCatching { map?.onResume() }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching {
                    map?.overlays?.filterIsInstance<CompassOverlay>()?.forEach { it.disableCompass() }
                    map?.onPause()
                }
            }
        }
        val allRemotePeers = remember(state.peers) { state.peers.filter { it.id != "self" } }
        val displayedCount = remember(peers) { peers.count { it.id != "self" } }
        val totalCount = allRemotePeers.size
        val favCount = remember(allRemotePeers) { allRemotePeers.count { it.favorite } }
        val countByLabel = remember(allRemotePeers) { allRemotePeers.groupingBy { it.networkLabel }.eachCount() }
        val activeFilterTitle = when {
            favoritesOnly && filter != null -> "$filter · 收藏"
            favoritesOnly -> "收藏"
            filter != null -> filter!!
            else -> "全部"
        }
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), shadowElevation = 3.dp, color = NrlCard.copy(alpha = 0.96f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = NrlSecondary, modifier = Modifier.padding(start = 12.dp))
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.s_e2fdfc48c1b307f6)) }, singleLine = true,
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        ),
                    )
                    Box {
                        IconButton(onClick = { showFilters = true }) { Icon(Icons.Rounded.FilterList, stringResource(R.string.s_ba6f93ba78ccd7da)) }
                        DropdownMenu(expanded = showFilters, onDismissRequest = { showFilters = false }) {
                            DropdownMenuItem(text = { Text("${stringResource(R.string.s_97bbf30137272c2c)} ($totalCount)") }, onClick = { filter = null; favoritesOnly = false; showFilters = false })
                            NetworkMode.entries.forEach { mode ->
                                val c = countByLabel[mode.name] ?: 0
                                DropdownMenuItem(text = { Text("${mode.label} ($c)") }, onClick = { filter = mode.name; showFilters = false })
                            }
                            DropdownMenuItem(text = { Text("${stringResource(R.string.generic_aprs)} (${countByLabel["APRS"] ?: 0})") }, onClick = { filter = "APRS"; showFilters = false })
                            DropdownMenuItem(
                                text = { Text("${if (favoritesOnly) stringResource(R.string.s_cdec35d15f2eb315) else stringResource(R.string.s_369572cf1e14ba07)} ($favCount)") },
                                onClick = { favoritesOnly = !favoritesOnly; showFilters = false },
                            )
                        }
                    }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Rounded.Settings, stringResource(R.string.s_6a21310d11e06094)) }
                }
            }
            // Device count + quick filter strip
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = NrlBlue.copy(alpha = 0.92f), shadowElevation = 2.dp) {
                    Text(
                        if (filter == null && !favoritesOnly && query.isBlank()) "共 $totalCount 台设备"
                        else "$activeFilterTitle: $displayedCount / $totalCount",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                MapFilterPill("全部 $totalCount", filter == null && !favoritesOnly) { filter = null; favoritesOnly = false }
                NetworkMode.entries.forEach { mode ->
                    val c = countByLabel[mode.name] ?: 0
                    MapFilterPill("${mode.label} $c", filter == mode.name) {
                        filter = if (filter == mode.name) null else mode.name
                    }
                }
                MapFilterPill("APRS ${countByLabel["APRS"] ?: 0}", filter == "APRS") {
                    filter = if (filter == "APRS") null else "APRS"
                }
                MapFilterPill("★ $favCount", favoritesOnly) { favoritesOnly = !favoritesOnly }
            }
            if (query.isNotBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = NrlCard, shadowElevation = 2.dp) {
                    Column {
                        peers.take(6).forEach { peer ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    mapView?.controller?.animateTo(GeoPoint(peer.latitude, peer.longitude))
                                    if ((mapView?.zoomLevelDouble ?: 0.0) < 13.0) mapView?.controller?.setZoom(14.0)
                                    selectedPeer = peer
                                    query = ""
                                }.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(peer.callsign, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                IconButton(onClick = { dispatch(AppAction.ToggleFavorite(peer.id)) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        Icons.Rounded.Star,
                                        contentDescription = if (peer.favorite) "取消收藏" else "收藏",
                                        tint = if (peer.favorite) Color(0xFFFFCC00) else NrlSecondary.copy(alpha = 0.45f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        if (peers.isEmpty()) Text(stringResource(R.string.s_7cd1bf3be0246ecb), color = NrlSecondary, modifier = Modifier.padding(12.dp))
                    }
                }
            }
        }
        val locatePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) {
                locateSelfOnMap(context, state.peers.firstOrNull { it.id == "self" }, mapView)
            } else {
                Toast.makeText(context, "未授予位置权限，无法定位", Toast.LENGTH_SHORT).show()
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MapControl(Icons.Rounded.Add, stringResource(R.string.s_aa7b374837459ace)) { mapView?.controller?.zoomIn() }
            MapControl(Icons.Rounded.Remove, stringResource(R.string.s_3081451677291fdc)) { mapView?.controller?.zoomOut() }
            MapControl(Icons.Rounded.GpsFixed, stringResource(R.string.s_934cb98429c0d194)) {
                val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (!hasPermission) {
                    locatePermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                } else {
                    locateSelfOnMap(context, state.peers.firstOrNull { it.id == "self" }, mapView)
                }
            }
            MapControl(Icons.Rounded.Map, stringResource(R.string.s_2df316ced7b19921)) {
                val next = when (state.locationSettings.mapType) {
                    LocationMapType.STANDARD -> LocationMapType.TERRAIN
                    LocationMapType.TERRAIN -> LocationMapType.SATELLITE
                    LocationMapType.SATELLITE -> LocationMapType.STANDARD
                }
                dispatch(AppAction.SetLocationSettings(state.locationSettings.copy(mapType = next)))
            }
        }
        val favoritePeers = remember(state.peers) {
            state.peers.filter { it.favorite }.sortedBy { it.callsign }
        }
        if (favoritePeers.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                favoritePeers.forEach { peer ->
                    Surface(shape = RoundedCornerShape(18.dp), color = NrlCard.copy(alpha = 0.96f), shadowElevation = 2.dp) {
                        Row(
                            Modifier.clickable {
                                mapView?.controller?.animateTo(GeoPoint(peer.latitude, peer.longitude))
                                if ((mapView?.zoomLevelDouble ?: 0.0) < 13.0) mapView?.controller?.setZoom(14.0)
                                selectedPeer = peer
                            }.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFCC00), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(peer.callsign, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
    val activePeer = selectedPeer?.let { current -> state.peers.firstOrNull { it.id == current.id } ?: current }
    activePeer?.let { peer ->
        PeerDetailSheet(
            peer = peer,
            selfPeer = state.peers.firstOrNull { it.id == "self" },
            track = state.tracks[peer.id].orEmpty(),
            isShowingTrack = peer.id in state.visibleTrackIds,
            onFocusCoordinate = { lat, lon -> mapView?.controller?.animateTo(GeoPoint(lat, lon)) },
            onToggleFavorite = { dispatch(AppAction.ToggleFavorite(peer.id)) },
            onToggleTrack = { dispatch(AppAction.ToggleTrack(peer.id)) },
            onClearTrack = { dispatch(AppAction.ClearTrack(peer.id)) },
            onNavigate = {
                val encodedLabel = Uri.encode(peer.callsign)
                val intent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("geo:${peer.latitude},${peer.longitude}?q=${peer.latitude},${peer.longitude}($encodedLabel)"),
                )
                runCatching { context.startActivity(intent) }.onFailure {
                    Toast.makeText(context, "未找到可用的地图导航应用", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { selectedPeer = null },
        )
    }
    if (showSettings) {
        LocationSettingsDialog(state, dispatch) { showSettings = false }
    }
}

@Composable
private fun LocationSettingsDialog(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit) {
    var settings by remember(state.locationSettings) { mutableStateOf(state.locationSettings) }
    var distanceText by remember(state.locationSettings) {
        mutableStateOf(state.locationSettings.maximumDistanceKm?.toInt()?.toString() ?: "")
    }
    var maxPerTypeText by remember(state.locationSettings) {
        mutableStateOf(state.locationSettings.maxDevicesPerType.toString())
    }
    var aprs by remember(state.nrlAprsSettings) { mutableStateOf(state.nrlAprsSettings.copy(ssid = state.nrlAprsSettings.ssid.coerceIn(0, 15))) }
    var ssidText by remember(state.nrlAprsSettings) { mutableStateOf(state.nrlAprsSettings.ssid.coerceIn(0, 15).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.s_c06b73c1d4b39e79)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.location_tracking), Modifier.weight(1f))
                    Switch(settings.trackingEnabled, { settings = settings.copy(trackingEnabled = it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.s_b66c211fc4488108), Modifier.weight(1f))
                    Switch(settings.sharingEnabled, { settings = settings.copy(sharingEnabled = it) })
                }
                OutlinedTextField(
                    value = settings.displayMinutes.toString(),
                    onValueChange = { settings = settings.copy(displayMinutes = it.filter(Char::isDigit).toIntOrNull() ?: 0) },
                    label = { Text(stringResource(R.string.location_display_minutes)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = distanceText,
                    onValueChange = { input ->
                        val digits = input.filter(Char::isDigit).take(6)
                        distanceText = digits
                        val km = digits.toDoubleOrNull()?.takeIf { it > 0.0 }
                        settings = settings.copy(maximumDistanceKm = km)
                    },
                    label = { Text("${stringResource(R.string.location_distance_limit)} (km)") },
                    supportingText = { Text("默认 5000 km（仅接收当前位置范围内设备，留空或填 0 不限制）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = maxPerTypeText,
                    onValueChange = { input ->
                        val digits = input.filter(Char::isDigit).take(5)
                        maxPerTypeText = digits
                        digits.toIntOrNull()?.let { parsed ->
                            settings = settings.copy(
                                maxDevicesPerType = parsed.coerceIn(
                                    LocationDisplaySettings.MIN_DEVICES_PER_TYPE,
                                    LocationDisplaySettings.MAX_DEVICES_PER_TYPE,
                                ),
                            )
                        }
                    },
                    label = { Text("每类最大设备数") },
                    supportingText = { Text("默认每类 2000 台（APRS / FMO / NRL 分别上限，范围 100–10000）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    LocationMapType.entries.forEach { type ->
                        FilterChip(selected = settings.mapType == type, onClick = { settings = settings.copy(mapType = type) }, label = {
                            Text(stringResource(when (type) {
                                LocationMapType.STANDARD -> R.string.location_map_standard
                                LocationMapType.TERRAIN -> R.string.location_map_terrain
                                LocationMapType.SATELLITE -> R.string.location_map_satellite
                            }))
                        })
                    }
                }
                Text(stringResource(R.string.location_nrl_aprs), fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.location_nrl_aprs), Modifier.weight(1f))
                    Switch(aprs.enabled, { aprs = aprs.copy(enabled = it) })
                }
                OutlinedTextField(
                    value = aprs.callsign,
                    onValueChange = { aprs = aprs.copy(callsign = it.uppercase().trim()) },
                    label = { Text(stringResource(R.string.s_139323f61009f630)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ssidText,
                    onValueChange = { input ->
                        val digits = input.filter(Char::isDigit).take(2)
                        val parsed = digits.toIntOrNull()
                        if (digits.isEmpty()) {
                            ssidText = ""
                            aprs = aprs.copy(ssid = 0)
                        } else if (parsed != null && parsed in 0..15) {
                            ssidText = parsed.toString()
                            aprs = aprs.copy(ssid = parsed)
                        } else if (parsed != null && parsed > 15) {
                            ssidText = "15"
                            aprs = aprs.copy(ssid = 15)
                        }
                    },
                    label = { Text("${stringResource(R.string.generic_ssid)} (0-15)") },
                    supportingText = { Text("APRS 规范范围：0–15（0 表示不带 SSID）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = aprs.host,
                    onValueChange = { aprs = aprs.copy(host = it.trim()) },
                    label = { Text(stringResource(R.string.s_2388cbc6a486af9f)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = aprs.port.toString(),
                    onValueChange = { aprs = aprs.copy(port = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 14580) },
                    label = { Text(stringResource(R.string.s_e71ac32b544b0ebf)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = aprs.passcode,
                    onValueChange = { aprs = aprs.copy(passcode = it.trim()) },
                    label = { Text(stringResource(R.string.generic_passcode)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = aprs.symbol,
                    onValueChange = { aprs = aprs.copy(symbol = it.take(2)) },
                    label = { Text(stringResource(R.string.generic_aprs_symbol)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = aprs.comment,
                    onValueChange = { aprs = aprs.copy(comment = it) },
                    label = { Text(stringResource(R.string.fmo_qso_comment)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = aprs.intervalSeconds.toString(),
                    onValueChange = { aprs = aprs.copy(intervalSeconds = it.filter(Char::isDigit).toIntOrNull() ?: 600) },
                    label = { Text(stringResource(R.string.fmo_beacon_interval)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.nrlAprsLastSent?.let { Text(stringResource(R.string.location_aprs_last_sent, java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it * 1000)))) }
                TextButton(onClick = { dispatch(AppAction.SendNrlAprsBeacon) }) { Text(stringResource(R.string.location_send_aprs)) }
            }
        },
        confirmButton = {
            Button(onClick = {
                dispatch(AppAction.SetLocationSettings(settings))
                dispatch(AppAction.SetNrlAprsSettings(aprs.copy(ssid = aprs.ssid.coerceIn(0, 15))))
                onDismiss()
            }) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

private fun tileSource(type: LocationMapType) = when (type) {
    LocationMapType.STANDARD -> TileSourceFactory.MAPNIK
    LocationMapType.TERRAIN -> TileSourceFactory.USGS_TOPO
    LocationMapType.SATELLITE -> TileSourceFactory.USGS_SAT
}

@Composable
private fun MapControl(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Surface(shape = CircleShape, color = NrlCard, shadowElevation = 2.dp) {
        IconButton(onClick = onClick) { Icon(icon, description, tint = NrlBlue) }
    }
}

@Composable
private fun MapFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) NrlText else NrlCard.copy(alpha = 0.94f),
        shadowElevation = 2.dp,
    ) {
        Text(
            label,
            color = if (selected) NrlCard else NrlText,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
        kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
        kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    return 2 * r * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
}

@SuppressLint("MissingPermission")
private fun locateSelfOnMap(context: android.content.Context, selfPeer: LocationPeer?, mapView: MapView?) {
    val map = mapView ?: return
    if (selfPeer != null && selfPeer.latitude.isFinite() && selfPeer.longitude.isFinite() &&
        selfPeer.latitude in -90.0..90.0 && selfPeer.longitude in -180.0..180.0
    ) {
        map.controller.animateTo(GeoPoint(selfPeer.latitude, selfPeer.longitude))
        if (map.zoomLevelDouble < 13.0) map.controller.setZoom(14.0)
        return
    }
    val manager = runCatching { context.getSystemService(LocationManager::class.java) }.getOrNull()
    val locationEnabled = manager != null && runCatching {
        androidx.core.location.LocationManagerCompat.isLocationEnabled(manager)
    }.getOrDefault(false)
    val enabledProviders = manager?.let {
        runCatching { it.getProviders(true).orEmpty() }.getOrDefault(emptyList())
    }.orEmpty()
    val candidateProviders = (enabledProviders + listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
    )).distinct()
    val best = manager?.let { lm ->
        candidateProviders
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .filter { it.latitude.isFinite() && it.longitude.isFinite() && it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }
            .maxByOrNull { it.time }
    }
    if (best != null) {
        map.controller.animateTo(GeoPoint(best.latitude, best.longitude))
        if (map.zoomLevelDouble < 13.0) map.controller.setZoom(14.0)
    } else if (!locationEnabled) {
        Toast.makeText(context, "系统定位（GPS）未开启，请先打开位置信息开关", Toast.LENGTH_SHORT).show()
    } else {
        Toast.makeText(context, "暂未获取到定位信号，请稍候或开启模拟定位", Toast.LENGTH_SHORT).show()
    }
}

private const val MAX_CALLSIGN_MARKERS_IN_VIEWPORT = 150
private val callsignBitmapCache = android.util.LruCache<String, android.graphics.Bitmap>(320)
private val clusterBitmapCache = android.util.LruCache<String, android.graphics.Bitmap>(64)

private fun createCallsignMarkerDrawable(
    context: android.content.Context,
    peer: LocationPeer,
    nowMs: Long,
): android.graphics.drawable.BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val dotTier = when {
        peer.id == "self" -> 0
        nowMs - peer.lastSeen <= 15 * 60_000 -> 1
        nowMs - peer.lastSeen <= 30 * 60_000 -> 2
        else -> 3
    }
    val cacheKey = "${peer.id == "self"}|${peer.favorite}|${peer.callsign}|$dotTier|${(density * 100).toInt()}"
    callsignBitmapCache.get(cacheKey)?.takeUnless { it.isRecycled }?.let { cached ->
        return android.graphics.drawable.BitmapDrawable(context.resources, cached)
    }
    val label = if (peer.favorite) "★ ${peer.callsign}" else peer.callsign
    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = if (peer.id == "self") android.graphics.Color.WHITE else android.graphics.Color.parseColor("#1C1C1E")
        textSize = 11f * density
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }
    val textWidth = textPaint.measureText(label)
    val fm = textPaint.fontMetrics
    val textHeight = fm.descent - fm.ascent
    val dotRadius = 3.5f * density
    val padH = 7f * density
    val padV = 4f * density
    val dotGap = 5f * density
    val pointerH = 5f * density
    val pillW = (padH * 2 + dotRadius * 2 + dotGap + textWidth).toInt().coerceAtLeast((44 * density).toInt())
    val pillH = (padV * 2 + textHeight).toInt().coerceAtLeast((22 * density).toInt())
    val totalH = pillH + pointerH.toInt() + (2 * density).toInt()

    val bitmap = android.graphics.Bitmap.createBitmap(pillW + (4 * density).toInt(), totalH, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val left = 2f * density
    val rect = android.graphics.RectF(left, 1f * density, left + pillW, 1f * density + pillH)
    val radius = pillH / 2f

    val bgColor = when {
        peer.id == "self" -> android.graphics.Color.parseColor("#007AFF")
        peer.favorite -> android.graphics.Color.parseColor("#FFF9E6")
        else -> android.graphics.Color.WHITE
    }
    val strokeColor = when {
        peer.id == "self" -> android.graphics.Color.parseColor("#0056B3")
        peer.favorite -> android.graphics.Color.parseColor("#F5B800")
        else -> android.graphics.Color.parseColor("#33000000")
    }
    val dotColor = when (dotTier) {
        0 -> android.graphics.Color.WHITE
        1 -> android.graphics.Color.parseColor("#34C759")
        2 -> android.graphics.Color.parseColor("#FF9500")
        else -> android.graphics.Color.parseColor("#8E8E93")
    }

    val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = bgColor
        style = android.graphics.Paint.Style.FILL
    }
    val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }
    canvas.drawRoundRect(rect, radius, radius, bgPaint)
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    // Pointer triangle at bottom center
    val cx = rect.centerX()
    val path = android.graphics.Path().apply {
        moveTo(cx - 4f * density, rect.bottom - 1f)
        lineTo(cx + 4f * density, rect.bottom - 1f)
        lineTo(cx, rect.bottom + pointerH)
        close()
    }
    canvas.drawPath(path, bgPaint)

    // Status dot
    val dotPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
    val dotCx = rect.left + padH + dotRadius
    canvas.drawCircle(dotCx, rect.centerY(), dotRadius, dotPaint)

    // Callsign text
    val textX = dotCx + dotRadius + dotGap
    val textY = rect.centerY() - (fm.ascent + fm.descent) / 2f
    canvas.drawText(label, textX, textY, textPaint)

    callsignBitmapCache.put(cacheKey, bitmap)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}

private fun createClusterHeatDrawable(
    context: android.content.Context,
    count: Int,
    colorInt: Int,
): android.graphics.drawable.BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val cacheKey = "$count|$colorInt|${(density * 100).toInt()}"
    clusterBitmapCache.get(cacheKey)?.takeUnless { it.isRecycled }?.let { cached ->
        return android.graphics.drawable.BitmapDrawable(context.resources, cached)
    }
    val sizeDp = when {
        count >= 20 -> 40f
        count >= 8 -> 34f
        count >= 3 -> 30f
        else -> 26f
    }
    val sizePx = (sizeDp * density).toInt()
    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val radius = sizePx / 2f - 2f * density

    val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = colorInt
        style = android.graphics.Paint.Style.FILL
    }
    val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    canvas.drawCircle(cx, cy, radius, fillPaint)
    canvas.drawCircle(cx, cy, radius, borderPaint)

    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = (if (count >= 100) 10.5f else 12f) * density
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val fm = textPaint.fontMetrics
    val textY = cy - (fm.ascent + fm.descent) / 2f
    canvas.drawText(count.toString(), cx, textY, textPaint)
    clusterBitmapCache.put(cacheKey, bitmap)
    return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeerDetailSheet(
    peer: LocationPeer,
    selfPeer: LocationPeer?,
    track: List<com.nrlptt.pttapp.location.TrackSample>,
    isShowingTrack: Boolean,
    onFocusCoordinate: (Double, Double) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleTrack: () -> Unit,
    onClearTrack: () -> Unit,
    onNavigate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var copiedRaw by remember(peer.id) { mutableStateOf(false) }
    val playback = remember(peer.id, track.size) { TrackPlaybackController(track) }
    var playbackPosition by remember(peer.id) { mutableStateOf(0f) }
    var playing by remember(peer.id) { mutableStateOf(false) }
    var playbackSpeed by remember(peer.id) { mutableStateOf(1) }

    LaunchedEffect(copiedRaw) {
        if (copiedRaw) {
            kotlinx.coroutines.delay(1500)
            copiedRaw = false
        }
    }
    LaunchedEffect(playing, playbackSpeed, playback) {
        while (playing) {
            val sample = playback.tick(50)
            playbackPosition = if (playback.durationMs <= 0L) 0f else (playback.positionMs.toFloat() / playback.durationMs.toFloat()).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
            if (sample != null) onFocusCoordinate(sample.latitude, sample.longitude)
            if (playback.state != TrackPlaybackState.PLAYING) playing = false
            kotlinx.coroutines.delay(50)
        }
    }

    val ageMs = (System.currentTimeMillis() - peer.lastSeen).coerceAtLeast(0L)
    val (statusLabel, statusColor) = when {
        peer.id == "self" || ageMs < 5 * 60_000L -> "在线" to NrlGreen
        ageMs < 30 * 60_000L -> "最近活跃" to NrlOrange
        else -> "离线" to NrlSecondary
    }
    val networkAccent = when (peer.networkLabel.uppercase()) {
        "NRL" -> NrlBlue
        "DMR" -> NrlGreen
        "FMO" -> NrlOrange
        else -> Color(0xFF8E24AA)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NrlBackground,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top header bar
            Box(Modifier.fillMaxWidth()) {
                Text(
                    "设备详情",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Text(stringResource(R.string.s_3fd47edce45b3603))
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header card: Callsign + status + network badge + favorite star
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NrlCard)
                        .border(0.5.dp, NrlBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                peer.callsign,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                peer.networkLabel.uppercase(),
                                color = networkAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(networkAccent.copy(alpha = 0.12f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            "$statusLabel · ${formatRelativeTime(ageMs)}",
                            fontSize = 12.sp,
                            color = NrlSecondary,
                        )
                    }
                    if (peer.id != "self") {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (peer.favorite) Color(0xFFFFB300).copy(alpha = 0.14f) else NrlElevated),
                        ) {
                            Icon(
                                imageVector = if (peer.favorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = if (peer.favorite) stringResource(R.string.s_dca60869e7d26839) else stringResource(R.string.s_60a53514eb9228a2),
                                tint = if (peer.favorite) Color(0xFFFFA000) else NrlSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                // Structured details card
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NrlCard)
                        .border(0.5.dp, NrlBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    val deviceSummary = buildString {
                        append(peer.deviceKind.ifBlank { stringResource(R.string.s_db897c1f62d51797) })
                        if (peer.symbol.isNotBlank()) {
                            val sym = AprsSymbolCatalog.description(peer.symbol)
                            if (sym.isNotBlank() && !sym.equals(peer.deviceKind, ignoreCase = true)) {
                                append(" · ")
                                append(sym)
                            }
                        }
                    }
                    PeerInfoRow(icon = Icons.Rounded.Radio, label = "设备类型", value = deviceSummary)
                    if (selfPeer != null && peer.id != "self") {
                        val from = GeoCoordinate(selfPeer.latitude, selfPeer.longitude)
                        val to = GeoCoordinate(peer.latitude, peer.longitude)
                        val distKm = GeoMath.distanceKm(from, to)
                        val bearing = GeoMath.bearingDegrees(from, to)
                        HorizontalDivider(color = NrlDivider)
                        PeerInfoRow(
                            icon = Icons.Rounded.Explore,
                            label = "距离与方位",
                            value = String.format("%.1f km · %.0f°", distKm, bearing),
                        )
                    }
                    HorizontalDivider(color = Color(0x12000000))
                    PeerInfoRow(
                        icon = Icons.Rounded.Place,
                        label = "坐标",
                        value = String.format("%.5f, %.5f", peer.latitude, peer.longitude),
                        monospace = true,
                    )
                    HorizontalDivider(color = Color(0x12000000))
                    PeerInfoRow(
                        icon = Icons.Rounded.AccessTime,
                        label = "更新时间",
                        value = formatRelativeTime(ageMs),
                    )
                    if (peer.comment.isNotBlank()) {
                        HorizontalDivider(color = NrlDivider)
                        PeerInfoRow(
                            icon = Icons.Rounded.ChatBubbleOutline,
                            label = "摘要",
                            value = peer.comment,
                            singleLine = false,
                        )
                    }
                    if (peer.rssi != null) {
                        HorizontalDivider(color = NrlDivider)
                        PeerInfoRow(
                            icon = Icons.Rounded.SignalCellularAlt,
                            label = "RSSI",
                            value = "${peer.rssi} dBm",
                            monospace = true,
                        )
                    }
                    if (peer.snr != null) {
                        HorizontalDivider(color = NrlDivider)
                        PeerInfoRow(
                            icon = Icons.Rounded.GraphicEq,
                            label = "SNR",
                            value = String.format("%.1f dB", peer.snr),
                            monospace = true,
                        )
                    }
                }

                // Raw APRS packet card with copy button
                if (peer.rawPacket.isNotBlank()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(0.5.dp, Color(0x14000000), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Description, null, tint = NrlBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "APRS 原始报文",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NrlSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background((if (copiedRaw) NrlGreen else NrlBlue).copy(alpha = 0.12f))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(peer.rawPacket))
                                        copiedRaw = true
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    if (copiedRaw) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    null,
                                    tint = if (copiedRaw) NrlGreen else NrlBlue,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    if (copiedRaw) "已复制" else "复制",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (copiedRaw) NrlGreen else NrlBlue,
                                )
                            }
                        }
                        Text(
                            peer.rawPacket,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NrlText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(NrlCodeBackground)
                                .padding(10.dp),
                        )
                    }
                }

                // Track playback controls when track has > 1 points
                if (track.size > 1) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(0.5.dp, Color(0x14000000), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Timeline, null, tint = NrlOrange, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "轨迹回放 (${track.size} 点)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NrlSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${playbackSpeed}x",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NrlBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NrlBlue.copy(alpha = 0.12f))
                                    .clickable {
                                        playbackSpeed = if (playbackSpeed == 4) 1 else playbackSpeed * 2
                                        playback.setSpeed(playbackSpeed)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    if (playing) playback.pause() else playback.play()
                                    playing = !playing
                                },
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(NrlBlue.copy(alpha = 0.12f)),
                            ) {
                                Icon(
                                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    null,
                                    tint = NrlBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Slider(
                            value = playbackPosition.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f,
                            onValueChange = {
                                playbackPosition = it.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
                                playback.seek(playbackPosition.toDouble())
                                playback.currentSample()?.let { sample -> onFocusCoordinate(sample.latitude, sample.longitude) }
                            },
                        )
                    }
                }

                // Bottom action buttons
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isShowingTrack) NrlOrange else NrlCard)
                            .border(
                                0.5.dp,
                                if (isShowingTrack) Color.Transparent else NrlBorder,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable(onClick = onToggleTrack)
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Timeline,
                            null,
                            tint = if (isShowingTrack) Color.White else NrlText,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isShowingTrack) "隐藏轨迹" else "显示轨迹 (${track.size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isShowingTrack) Color.White else NrlText,
                            maxLines = 1,
                        )
                    }
                    if (track.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NrlCard)
                                .border(0.5.dp, NrlBorder, RoundedCornerShape(12.dp))
                                .clickable(onClick = onClearTrack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.location_clear_track),
                                tint = Color(0xFFE53935),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Button(
                    onClick = onNavigate,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NrlBlue),
                ) {
                    Icon(Icons.Rounded.Navigation, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("导航到此位置", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PeerInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    monospace: Boolean = false,
    singleLine: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = NrlBlue, modifier = Modifier.size(18.dp))
        Text(label, fontSize = 13.sp, color = NrlSecondary)
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            maxLines = if (singleLine) 1 else 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

private fun formatRelativeTime(ageMs: Long): String {
    val sec = ageMs / 1000L
    return when {
        sec < 60 -> "刚刚"
        sec < 3600 -> "${sec / 60} 分钟前"
        sec < 86400 -> "${sec / 3600} 小时前"
        else -> "${sec / 86400} 天前"
    }
}
