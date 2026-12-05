@file:Suppress("DEPRECATION")

package com.example.automations.ui.screen

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.LocationSearchResult
import com.example.automations.ui.component.*
import com.example.automations.ui.theme.*
import com.example.automations.util.LocationSearchHelper
import com.example.automations.util.PermissionHelper
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.Polygon
import org.maplibre.android.annotations.PolygonOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.net.UnknownHostException
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapRegionSelectorScreen(
    initialLat: Double,
    initialLng: Double,
    initialRadius: Float,
    initialTrigger: String,
    initialPreset: String = "250m",
    onConfirmRegion: (Double, Double, Float, GeofenceTransitionType, String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var selectedCenter by remember(initialLat, initialLng) { mutableStateOf(LatLng(initialLat, initialLng)) }
    var selectedRadius by remember(initialRadius) { mutableStateOf(Math.round(initialRadius).toFloat().coerceAtLeast(50f)) }
    var selectedPreset by remember(initialPreset, initialRadius) {
        val p = if (initialPreset in listOf("100m", "250m", "500m", "1km", "Custom")) {
            initialPreset
        } else {
            when (Math.round(initialRadius).toInt()) {
                100 -> "100m"
                250 -> "250m"
                500 -> "500m"
                1000 -> "1km"
                else -> "Custom"
            }
        }
        mutableStateOf(p)
    }
    var selectedTrigger by remember(initialTrigger) {
        val trans = try {
            GeofenceTransitionType.valueOf(initialTrigger)
        } catch (e: Exception) {
            GeofenceTransitionType.ENTER
        }
        mutableStateOf(trans)
    }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var markerInstance by remember { mutableStateOf<Marker?>(null) }
    var polygonInstance by remember { mutableStateOf<Polygon?>(null) }
    var mapLoadError by remember { mutableStateOf<String?>(null) }
    var isLocating by remember { mutableStateOf(false) }

    // Location search state
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<LocationSearchResult>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var isSearchDropdownVisible by remember { mutableStateOf(false) }

    var bottomPanelHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val bottomPanelHeightDp = remember(bottomPanelHeightPx, density) {
        with(density) { bottomPanelHeightPx.toDp() }
    }

    val selectedStyleUrl = remember { "https://tiles.openfreemap.org/styles/liberty" }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            onStart()
            onResume()
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // Helper to refresh marker and circular geofence polygon
    fun updateMapOverlays(map: MapLibreMap, center: LatLng, radius: Float) {
        val points = createGeodesicCircle(center, radius.toDouble())
        val currentPoly = polygonInstance
        if (currentPoly != null) {
            currentPoly.points = points
        } else {
            polygonInstance = map.addPolygon(
                PolygonOptions()
                    .addAll(points)
                    .fillColor(0x332196F3.toInt())
                    .strokeColor(0xFF1976D2.toInt())
            )
        }

        val currentMarker = markerInstance
        if (currentMarker != null) {
            currentMarker.position = center
            currentMarker.snippet = "${String.format(Locale.US, "%.5f", center.latitude)}, ${String.format(Locale.US, "%.5f", center.longitude)}"
        } else {
            markerInstance = map.addMarker(
                MarkerOptions()
                    .position(center)
                    .title("Geofence Center")
                    .snippet("${String.format(Locale.US, "%.5f", center.latitude)}, ${String.format(Locale.US, "%.5f", center.longitude)}")
            )
        }
    }

    // Synchronize overlay shapes when selectedCenter or selectedRadius changes
    LaunchedEffect(selectedCenter, selectedRadius, mapInstance) {
        mapInstance?.let { map ->
            updateMapOverlays(map, selectedCenter, selectedRadius)
        }
    }

    // Execution routine for location recentering (moves camera ONLY, preserves geofence center)
    fun executeLocationRecenter() {
        isLocating = true
        isSearchDropdownVisible = false
        keyboardController?.hide()
        focusManager.clearFocus()
        fetchCurrentLocation(
            context = context,
            onSuccess = { loc ->
                isLocating = false
                val target = LatLng(loc.latitude, loc.longitude)
                mapInstance?.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(target, 15.0),
                    1000
                )
            },
            onFailure = { errorMsg ->
                isLocating = false
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(errorMsg)
                }
            }
        )
    }

    // Debounce and search places/addresses as user types
    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.length < 2) {
            searchResults = emptyList()
            searchError = null
            isSearching = false
            if (trimmed.isEmpty()) {
                isSearchDropdownVisible = false
            }
            return@LaunchedEffect
        }

        delay(400)
        isSearching = true
        searchError = null
        isSearchDropdownVisible = true

        try {
            val results = LocationSearchHelper.searchLocations(
                query = trimmed,
                biasLat = selectedCenter.latitude,
                biasLng = selectedCenter.longitude,
                context = context
            )
            searchResults = results
            isSearching = false
            searchError = null
        } catch (e: UnknownHostException) {
            isSearching = false
            searchResults = emptyList()
            searchError = "No internet connection. Please check your network."
        } catch (e: Exception) {
            isSearching = false
            searchResults = emptyList()
            searchError = "Search service unavailable. Please try again."
        }
    }

    // Handles selecting a location search result: updates geofence center, marker, circle, and camera
    val onSelectSearchResult: (LocationSearchResult) -> Unit = { result ->
        selectedCenter = LatLng(result.latitude, result.longitude)
        mapInstance?.let { map ->
            updateMapOverlays(map, selectedCenter, selectedRadius)
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(selectedCenter, 15.0),
                1000
            )
        }
        isSearchDropdownVisible = false
        keyboardController?.hide()
        focusManager.clearFocus()
    }

    // Permission launcher for location requests
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
                      (permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        if (granted) {
            executeLocationRecenter()
        } else {
            isLocating = false
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Location permission is needed to center on your position.")
            }
        }
    }

    val onRecenterClick: () -> Unit = {
        if (!isLocating) {
            if (!PermissionHelper.hasAnyLocationPermission(context)) {
                isLocating = true
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            } else {
                executeLocationRecenter()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Select Region",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap map to set center point",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onNavigateBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Fullscreen MapLibre Native MapView
            AndroidView(
                factory = {
                    mapView.apply {
                        addOnDidFailLoadingMapListener { error ->
                            mapLoadError = error
                        }
                        getMapAsync { map ->
                            mapInstance = map
                            map.cameraPosition = CameraPosition.Builder()
                                .target(selectedCenter)
                                .zoom(14.0)
                                .build()

                            map.setStyle(Style.Builder().fromUri(selectedStyleUrl)) { _ ->
                                mapLoadError = null
                                updateMapOverlays(map, selectedCenter, selectedRadius)
                            }

                            map.addOnMapClickListener { point ->
                                selectedCenter = LatLng(point.latitude, point.longitude)
                                updateMapOverlays(map, selectedCenter, selectedRadius)
                                isSearchDropdownVisible = false
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                true
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Search Bar & Results Dropdown floating at top of the map
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Compact Search Bar Surface
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    elevation = 6.dp,
                    shape = ShapeFull
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search places or addresses",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it
                                    if (it.trim().length >= 2) {
                                        isSearchDropdownVisible = true
                                    }
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    searchResults = emptyList()
                                    searchError = null
                                    isSearchDropdownVisible = false
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Search Results / Status Dropdown Card
                AnimatedVisibility(
                    visible = isSearchDropdownVisible && (isSearching || searchError != null || searchResults.isNotEmpty() || (searchQuery.trim().length >= 2 && searchResults.isEmpty())),
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy)),
                    exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy))
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        elevation = 8.dp,
                        shape = ShapeLarge
                    ) {
                        if (isSearching && searchResults.isEmpty()) {
                            // Loading state
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Searching places...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (searchError != null) {
                            // Error or offline state
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Default.CloudOff,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                    backgroundColor = MaterialTheme.colorScheme.errorContainer,
                                    iconColor = MaterialTheme.colorScheme.error,
                                    shape = ShapeSmall
                                )
                                Text(
                                    text = searchError ?: "Search failed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { isSearchDropdownVisible = false },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Dismiss",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else if (searchResults.isEmpty() && !isSearching && searchQuery.trim().length >= 2) {
                            // Empty results state
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Default.SearchOff,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                    backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    shape = ShapeSmall
                                )
                                Text(
                                    text = "No matching locations found",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { isSearchDropdownVisible = false },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Dismiss",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else if (searchResults.isNotEmpty()) {
                            // Results list
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(searchResults) { index, result ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectSearchResult(result) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        IconBadge(
                                            icon = Icons.Default.Place,
                                            size = 36.dp,
                                            iconSize = 18.dp,
                                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                                            iconColor = MaterialTheme.colorScheme.primary,
                                            shape = ShapeSmall
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = result.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (result.subtitle.isNotEmpty()) {
                                                Text(
                                                    text = result.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (index < searchResults.lastIndex) {
                                        SpacedDivider(modifier = Modifier.padding(horizontal = 14.dp), verticalPadding = 0.dp)
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Hint Badge (visible only when search dropdown is closed)
                AnimatedVisibility(
                    visible = !isSearchDropdownVisible,
                    enter = expandVertically(animationSpec = tween(200)),
                    exit = shrinkVertically(animationSpec = tween(150))
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        elevation = 3.dp,
                        shape = ShapeLarge
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Tap map or search to position geofence",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                // 4. Map Tile Loading Error Banner (if offline or tile failure)
                AnimatedVisibility(
                    visible = mapLoadError != null && !isSearchDropdownVisible,
                    enter = expandVertically(animationSpec = tween(200)),
                    exit = shrinkVertically(animationSpec = tween(150))
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    InfoBanner(
                        message = "Online tiles unavailable. Offline selection active.",
                        variant = BannerVariant.Warning,
                        onDismiss = { mapLoadError = null }
                    )
                }
            }

            // Recenter "My Location" FAB
            FloatingActionButton(
                onClick = onRecenterClick,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 16.dp,
                        bottom = if (bottomPanelHeightDp > 0.dp) bottomPanelHeightDp + 16.dp else 220.dp
                    ),
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                if (isLocating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = "Recenter on My Location",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Optimized Compact Bottom Panel
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .onGloballyPositioned { coordinates ->
                        bottomPanelHeightPx = coordinates.size.height
                    }
                    .navigationBarsPadding(),
                elevation = 8.dp,
                shape = ShapeTopSheet
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Selected Location: Compact Lat / Lng Display
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Place,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Center:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${String.format(Locale.US, "%.5f", selectedCenter.latitude)}, ${String.format(Locale.US, "%.5f", selectedCenter.longitude)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // 2. Radius: Clearly show current radius & compact presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Radius:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${selectedRadius.toInt()} m",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("100m", "250m", "500m", "1km", "Custom").forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = {
                                    selectedPreset = preset
                                    val r = when (preset) {
                                        "100m" -> 100f
                                        "250m" -> 250f
                                        "500m" -> 500f
                                        "1km" -> 1000f
                                        else -> selectedRadius
                                    }
                                    selectedRadius = r
                                },
                                label = {
                                    Text(preset, style = MaterialTheme.typography.labelSmall)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                            )
                        }
                    }

                    if (selectedPreset == "Custom") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "50m",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = selectedRadius,
                                onValueChange = { selectedRadius = Math.round(it).toFloat() },
                                valueRange = 50f..3000f,
                                steps = 58,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "3km",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 3. Trigger: Compact two-option selection
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedTrigger == GeofenceTransitionType.ENTER,
                            onClick = { selectedTrigger = GeofenceTransitionType.ENTER },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Entering", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                        )
                        FilterChip(
                            selected = selectedTrigger == GeofenceTransitionType.EXIT,
                            onClick = { selectedTrigger = GeofenceTransitionType.EXIT },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Exiting", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                        )
                    }

                    // 4. Apply: Prominent futuristic CTA button
                    HudActionButton(
                        text = "Apply Region",
                        onClick = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onConfirmRegion(
                                selectedCenter.latitude,
                                selectedCenter.longitude,
                                selectedRadius,
                                selectedTrigger,
                                selectedPreset
                            )
                        },
                        icon = Icons.Default.Check,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Generates vertices for a geographic circle with the given radius in meters on the Earth's surface.
 */
private fun createGeodesicCircle(center: LatLng, radiusMeters: Double, numPoints: Int = 64): List<LatLng> {
    val points = ArrayList<LatLng>(numPoints + 1)
    val earthRadius = 6378137.0 // Earth equatorial radius in meters
    val latRad = Math.toRadians(center.latitude)
    val lngRad = Math.toRadians(center.longitude)
    val dR = radiusMeters / earthRadius

    for (i in 0..numPoints) {
        val angle = 2.0 * Math.PI * i / numPoints
        val pointLatRad = Math.asin(
            Math.sin(latRad) * Math.cos(dR) +
            Math.cos(latRad) * Math.sin(dR) * Math.cos(angle)
        )
        val pointLngRad = lngRad + Math.atan2(
            Math.sin(angle) * Math.sin(dR) * Math.cos(latRad),
            Math.cos(dR) - Math.sin(latRad) * Math.sin(pointLatRad)
        )
        points.add(LatLng(Math.toDegrees(pointLatRad), Math.toDegrees(pointLngRad)))
    }
    return points
}

@SuppressLint("MissingPermission")
private fun fetchCurrentLocation(
    context: Context,
    onSuccess: (android.location.Location) -> Unit,
    onFailure: (String) -> Unit
) {
    if (!PermissionHelper.hasAnyLocationPermission(context)) {
        onFailure("Location permission has not been granted.")
        return
    }

    try {
        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val cancellationTokenSource = CancellationTokenSource()

        val priority = if (PermissionHelper.hasFineLocation(context)) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        fusedClient.getCurrentLocation(priority, cancellationTokenSource.token)
            .addOnSuccessListener { location ->
                if (location != null) {
                    onSuccess(location)
                } else {
                    fusedClient.lastLocation
                        .addOnSuccessListener { lastLoc ->
                            if (lastLoc != null) {
                                onSuccess(lastLoc)
                            } else {
                                onFailure("Could not determine location. Please verify GPS is enabled.")
                            }
                        }
                        .addOnFailureListener {
                            onFailure("Failed to retrieve cached location. Please check device location settings.")
                        }
                }
            }
            .addOnFailureListener { exception ->
                fusedClient.lastLocation
                    .addOnSuccessListener { lastLoc ->
                        if (lastLoc != null) {
                            onSuccess(lastLoc)
                        } else {
                            onFailure(exception.localizedMessage ?: "Failed to acquire location fix.")
                        }
                    }
                    .addOnFailureListener {
                        onFailure(exception.localizedMessage ?: "Location request failed.")
                    }
            }
    } catch (e: SecurityException) {
        onFailure("Location permission denied by system.")
    } catch (e: Exception) {
        onFailure(e.localizedMessage ?: "An error occurred while fetching location.")
    }
}