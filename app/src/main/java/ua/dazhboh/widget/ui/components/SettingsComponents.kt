package ua.dazhboh.widget.ui.components

import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import coil.size.Size
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.model.WidgetThemeMode
import ua.dazhboh.widget.data.network.YasnoAddressLookupClient
import ua.dazhboh.widget.data.network.YasnoAddressOption
import ua.dazhboh.widget.data.network.YasnoSettlementOption
import ua.dazhboh.widget.data.update.AppUpdateUiState
import ua.dazhboh.widget.ui.AddressLookupUiState
import ua.dazhboh.widget.ui.ManualRegionDefaults
import ua.dazhboh.widget.ui.locString
import ua.dazhboh.widget.ui.theme.AccentAmber
import ua.dazhboh.widget.ui.theme.CardBg
import ua.dazhboh.widget.ui.theme.CardBorder
import ua.dazhboh.widget.ui.theme.CheckGreen
import ua.dazhboh.widget.ui.theme.InputBg
import ua.dazhboh.widget.ui.theme.InputBorder
import ua.dazhboh.widget.ui.theme.ScreenBorder
import ua.dazhboh.widget.ui.theme.TextDark
import ua.dazhboh.widget.ui.theme.TextMuted

private val SettingsCardShape = RoundedCornerShape(20.dp)

@Composable
fun SettingsAccordionCard(
    title: String,
    isComplete: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    showStatusIcon: Boolean = true,
    content: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "settingsChevron"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(CardBg, SettingsCardShape)
            .border(1.5.dp, CardBorder, SettingsCardShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextDark
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showStatusIcon) {
                    Icon(
                        imageVector = if (isComplete) Icons.Rounded.Check else Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        tint = if (isComplete) CheckGreen else AccentAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = TextDark,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(240, easing = FastOutSlowInEasing)) +
                fadeIn(tween(200, easing = FastOutSlowInEasing)),
            exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) +
                fadeOut(tween(150, easing = FastOutSlowInEasing))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = ScreenBorder, thickness = 1.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LocationCard(
    name: String,
    onNameChange: (String) -> Unit,
    selectedRegion: RegionSource?,
    regions: List<RegionSource>,
    onRegionSelect: (RegionSource) -> Unit,
    selectedQueue: String,
    onQueueSelect: (String) -> Unit,
    onManualQueueSelect: (RegionSource, String) -> Unit = { region, queue ->
        onRegionSelect(region)
        onQueueSelect(queue)
    },
    resolvedFeedQueue: String = "",
    resolvedFeedSummary: String = "",
    addressLookup: AddressLookupUiState = AddressLookupUiState(),
    onToggleAddressLookup: () -> Unit = {},
    onAddressCityQueryChange: (String) -> Unit = {},
    onSelectAddressSettlement: (YasnoSettlementOption) -> Unit = {},
    onAddressStreetQueryChange: (String) -> Unit = {},
    onSelectAddressStreet: (YasnoAddressOption) -> Unit = {},
    onAddressHouseQueryChange: (String) -> Unit = {},
    onSelectAddressHouse: (YasnoAddressOption) -> Unit = {},
    isEnglish: Boolean = false,
    isComplete: Boolean = false,
    expanded: Boolean = true,
    onToggleExpanded: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hasResolvedAddress = resolvedFeedQueue.isNotBlank() || addressLookup.resolvedGroup != null
    val resolvedStatusText = run {
        val resolvedGroup = addressLookup.resolvedGroup
        when {
            resolvedGroup != null -> {
                val dsoName = YasnoAddressLookupClient.friendlyDsoName(
                    resolvedGroup.dsoId,
                    resolvedGroup.dsoName,
                    isEnglish
                )
                locString(R.string.addr_lookup_status_format, resolvedGroup.queueKey, dsoName)
            }
            resolvedFeedQueue.isNotBlank() -> {
                val dsoName = YasnoAddressLookupClient.defaultDsoNameForAppRegion(
                    selectedRegion?.id.orEmpty(),
                    isEnglish
                )
                if (dsoName.isNotBlank()) {
                    locString(R.string.addr_lookup_status_format, resolvedFeedQueue, dsoName)
                } else {
                    resolvedFeedSummary.ifBlank { resolvedFeedQueue }
                }
            }
            else -> ""
        }
    }

    val manualRegions = remember(regions) { ManualRegionDefaults.manualRegions(regions) }
    val displayedManualRegion = remember(manualRegions, selectedRegion?.id, hasResolvedAddress) {
        ManualRegionDefaults.resolveInitialManualRegion(
            regions = manualRegions,
            activeRegionId = selectedRegion?.id.orEmpty(),
            hasResolvedAddress = hasResolvedAddress
        )
    }
    var manualExpanded by remember { mutableStateOf(false) }

    SettingsAccordionCard(
        title = locString(R.string.section_location),
        isComplete = isComplete,
        expanded = expanded,
        onToggle = onToggleExpanded,
        modifier = modifier
    ) {
        Text(text = locString(R.string.field_name), fontSize = 12.sp, color = TextDark)
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            placeholder = { Text(locString(R.string.placeholder_name), color = Color(0xFFAAAAAA)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = InputBg,
                unfocusedContainerColor = InputBg,
                focusedBorderColor = AccentAmber,
                unfocusedBorderColor = InputBorder,
                focusedTextColor = TextDark,
                unfocusedTextColor = TextDark
            ),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Primary: Address-based lookup first (auto-resolves region/DSO from settlement)
        InlineYasnoAddressLookupSection(
            state = addressLookup,
            resolvedStatusText = resolvedStatusText,
            onToggle = onToggleAddressLookup,
            onCityQueryChange = onAddressCityQueryChange,
            onSelectSettlement = onSelectAddressSettlement,
            onStreetQueryChange = onAddressStreetQueryChange,
            onSelectStreet = onSelectAddressStreet,
            onHouseQueryChange = onAddressHouseQueryChange,
            onSelectHouse = onSelectAddressHouse
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Secondary: Collapsible manual region + queue selection (auto-synced with address lookup)
        val activeManualSummary = if (selectedRegion != null && selectedQueue.isNotBlank()) {
            val regLabel = if (isEnglish) selectedRegion.nameEn else selectedRegion.name
            "$regLabel · $selectedQueue"
        } else {
            ""
        }

        ManualRegionQueueSection(
            expanded = manualExpanded,
            onToggle = { manualExpanded = !manualExpanded },
            activeSummary = activeManualSummary,
            displayedRegion = displayedManualRegion,
            manualRegions = manualRegions,
            selectedRegionId = selectedRegion?.id.orEmpty(),
            selectedQueue = selectedQueue,
            isEnglish = isEnglish,
            onSelectManualRegion = { region ->
                onRegionSelect(region)
            },
            onSelectManualQueue = { region, queue ->
                onManualQueueSelect(region, queue)
            }
        )
    }
}

@Composable
private fun ResolvedAddressStatusCard(
    statusText: String,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Color(0xFFF6FAF7), cardShape)
            .border(1.dp, Color(0xFFD4E6D9), cardShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF2E9E5B),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = statusText,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF1F2937),
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ManualRegionQueueSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    activeSummary: String,
    displayedRegion: RegionSource?,
    manualRegions: List<RegionSource>,
    selectedRegionId: String,
    selectedQueue: String,
    isEnglish: Boolean,
    onSelectManualRegion: (RegionSource) -> Unit,
    onSelectManualQueue: (RegionSource, String) -> Unit
) {
    var expandedRegionDropdown by remember { mutableStateOf(false) }
    val sectionShape = RoundedCornerShape(12.dp)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "manualRegionChevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(sectionShape)
            .background(InputBg, sectionShape)
            .border(1.dp, InputBorder, sectionShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = locString(R.string.manual_location_toggle),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextDark
                    )
                    if (!expanded && activeSummary.isNotBlank()) {
                        Text(
                            text = activeSummary,
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = TextDark,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = chevronRotation }
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            ) {
                HorizontalDivider(color = ScreenBorder, thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Text(text = locString(R.string.field_region), fontSize = 12.sp, color = TextDark)
                Spacer(modifier = Modifier.height(4.dp))
                val regionTitle = displayedRegion?.let { if (isEnglish) it.nameEn else it.name } ?: ""
                ExposedDropdownMenuBox(
                    expanded = expandedRegionDropdown,
                    onExpandedChange = { expandedRegionDropdown = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = regionTitle,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = locString(R.string.placeholder_region),
                                color = TextMuted
                            )
                        },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedRegionDropdown)
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = CardBg,
                            unfocusedContainerColor = CardBg,
                            focusedBorderColor = AccentAmber,
                            unfocusedBorderColor = InputBorder,
                            focusedTextColor = TextDark,
                            unfocusedTextColor = TextDark,
                            focusedTrailingIconColor = TextMuted,
                            unfocusedTrailingIconColor = TextMuted
                        ),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                            .fillMaxWidth()
                    )

                    ExposedDropdownMenu(
                        expanded = expandedRegionDropdown,
                        onDismissRequest = { expandedRegionDropdown = false },
                        containerColor = InputBg,
                        modifier = Modifier.heightIn(max = 320.dp)
                    ) {
                        for (region in manualRegions) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isEnglish) region.nameEn else region.name,
                                        color = TextDark,
                                        fontSize = 14.sp
                                    )
                                },
                                onClick = {
                                    expandedRegionDropdown = false
                                    onSelectManualRegion(region)
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                            )
                        }
                    }
                }

                val queues = ManualRegionDefaults.queuesForRegion(
                    region = displayedRegion,
                    activeQueue = if (displayedRegion?.id == selectedRegionId) selectedQueue else ""
                )
                if (displayedRegion == null || queues.isEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = locString(R.string.placeholder_queue),
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                } else {
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(text = locString(R.string.field_queue), fontSize = 12.sp, color = TextDark)
                    Spacer(modifier = Modifier.height(6.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        for (q in queues) {
                            val isSelected = ManualRegionDefaults.isQueueActive(
                                displayedRegion = displayedRegion,
                                queue = q,
                                activeRegionId = selectedRegionId,
                                activeQueue = selectedQueue
                            )
                            val chipBg = if (isSelected) AccentAmber else CardBg
                            val chipTextColor = if (isSelected) Color.White else TextDark
                            val chipBorderColor = if (isSelected) AccentAmber else InputBorder

                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(chipBg, CircleShape)
                                    .border(1.dp, chipBorderColor, CircleShape)
                                    .clickable {
                                        onSelectManualQueue(displayedRegion, q)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = q,
                                    color = chipTextColor,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = locString(R.string.hint_queue),
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineYasnoAddressLookupSection(
    state: AddressLookupUiState,
    resolvedStatusText: String,
    onToggle: () -> Unit,
    onCityQueryChange: (String) -> Unit,
    onSelectSettlement: (YasnoSettlementOption) -> Unit,
    onStreetQueryChange: (String) -> Unit,
    onSelectStreet: (YasnoAddressOption) -> Unit,
    onHouseQueryChange: (String) -> Unit,
    onSelectHouse: (YasnoAddressOption) -> Unit
) {
    val toggleShape = RoundedCornerShape(12.dp)
    val chevronRotation by animateFloatAsState(
        targetValue = if (state.expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "addrLookupChevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(toggleShape)
            .background(InputBg, toggleShape)
            .border(1.dp, InputBorder, toggleShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = AccentAmber,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = locString(R.string.addr_lookup_toggle),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextDark
                )
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = TextDark,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = chevronRotation }
            )
        }

        if (!state.expanded && resolvedStatusText.isNotBlank()) {
            ResolvedAddressStatusCard(
                statusText = resolvedStatusText,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            )
        }

        AnimatedVisibility(
            visible = state.expanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            ) {
                HorizontalDivider(color = ScreenBorder, thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))

                if (state.isLoadingTarget) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = AccentAmber
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = locString(R.string.addr_lookup_loading),
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                } else if (state.catalogReady) {
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardBg,
                        unfocusedContainerColor = CardBg,
                        focusedBorderColor = AccentAmber,
                        unfocusedBorderColor = InputBorder,
                        focusedTextColor = TextDark,
                        unfocusedTextColor = TextDark
                    )

                    // Step 1: Settlement / City (auto-resolves Yasno region & DSO)
                    Text(
                        text = locString(R.string.addr_lookup_city_label),
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                    if (state.selectedSettlement == null && state.cityQuery.isBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (quickCity in listOf("Київ", "Дніпро", "Кривий Ріг")) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(CardBg, CircleShape)
                                        .border(1.dp, InputBorder, CircleShape)
                                        .clickable { onCityQueryChange(quickCity) }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(text = quickCity, fontSize = 11.sp, color = TextDark)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = state.cityQuery,
                        onValueChange = onCityQueryChange,
                        placeholder = { Text(locString(R.string.addr_lookup_city_hint), color = Color(0xFFAAAAAA), fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.isLoadingCities) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = locString(R.string.addr_lookup_loading), fontSize = 11.sp, color = TextMuted)
                    } else if (state.settlementSuggestions.isNotEmpty() && state.selectedSettlement == null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (settlement in state.settlementSuggestions) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CardBg, RoundedCornerShape(10.dp))
                                        .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                                        .clickable { onSelectSettlement(settlement) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(text = settlement.value, fontSize = 12.sp, color = TextDark)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    // Step 2: Street autocomplete (enabled after settlement resolves region/DSO)
                    if (state.selectedSettlement != null) {
                        Text(
                            text = locString(R.string.addr_lookup_street_label),
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = state.streetQuery,
                            onValueChange = onStreetQueryChange,
                            placeholder = { Text(locString(R.string.addr_lookup_street_hint), color = Color(0xFFAAAAAA), fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.isLoadingStreets) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = locString(R.string.addr_lookup_loading), fontSize = 11.sp, color = TextMuted)
                        } else if (state.streetSuggestions.isNotEmpty() && state.selectedStreet == null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                for (street in state.streetSuggestions) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(CardBg, RoundedCornerShape(8.dp))
                                            .border(1.dp, CardBorder, RoundedCornerShape(8.dp))
                                            .clickable { onSelectStreet(street) }
                                            .padding(horizontal = 10.dp, vertical = 7.dp)
                                    ) {
                                        Text(text = street.value, fontSize = 12.sp, color = TextDark)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Step 3: House selector/filter
                    if (state.selectedStreet != null) {
                        Text(
                            text = locString(R.string.addr_lookup_house_label),
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = state.houseQuery,
                            onValueChange = onHouseQueryChange,
                            placeholder = { Text(locString(R.string.addr_lookup_house_hint), color = Color(0xFFAAAAAA), fontSize = 13.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val trimmed = state.houseQuery.trim()
                                    val match = state.houseSuggestions.firstOrNull {
                                        it.value.equals(trimmed, ignoreCase = true)
                                    } ?: state.houseSuggestions.firstOrNull()
                                    if (match != null) {
                                        onSelectHouse(match)
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(10.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.isLoadingHouses) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = locString(R.string.addr_lookup_loading), fontSize = 11.sp, color = TextMuted)
                        } else if (state.houseSuggestions.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (house in state.houseSuggestions) {
                                    val isSelected = house.id == state.selectedHouse?.id
                                    val chipBg = if (isSelected) AccentAmber else CardBg
                                    val chipText = if (isSelected) Color.White else TextDark
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(chipBg, CircleShape)
                                            .border(1.dp, if (isSelected) AccentAmber else InputBorder, CircleShape)
                                            .clickable { onSelectHouse(house) }
                                            .padding(horizontal = 11.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = house.value,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = chipText
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Step 4: Clean light status card with green checkmark
                    if (state.isResolvingGroup) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = AccentAmber
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = locString(R.string.addr_lookup_loading), fontSize = 12.sp, color = TextMuted)
                        }
                    } else if (resolvedStatusText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        ResolvedAddressStatusCard(statusText = resolvedStatusText)
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.error,
                        fontSize = 11.sp,
                        color = Color(0xFFB91C1C)
                    )
                }
            }
        }
    }
}

@Composable
fun NotificationsCard(
    notifyChanges: Boolean,
    onNotifyChangesChange: (Boolean) -> Unit,
    notifyReminders: Boolean,
    onNotifyRemindersChange: (Boolean) -> Unit,
    reminderMinutes: Int,
    onReminderMinutesChange: (Int) -> Unit,
    dndEnabled: Boolean,
    onDndEnabledChange: (Boolean) -> Unit,
    dndStart: String,
    onDndStartChange: (String) -> Unit,
    dndEnd: String,
    onDndEndChange: (String) -> Unit,
    dndSilentMode: Boolean = false,
    onDndSilentModeChange: (Boolean) -> Unit = {},
    isNotificationsAllowed: Boolean,
    onRequestNotificationsPermission: () -> Unit,
    isExactAlarmsAllowed: Boolean,
    onRequestExactAlarmsPermission: () -> Unit,
    isBatteryOptimizationIgnored: Boolean = false,
    onOpenBatteryOptimization: () -> Unit,
    isComplete: Boolean = false,
    expanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    SettingsAccordionCard(
        title = locString(R.string.section_notifications),
        isComplete = isComplete,
        expanded = expanded,
        onToggle = onToggleExpanded,
        modifier = modifier
    ) {

        // Toggle 1: Schedule changes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = locString(R.string.toggle_schedule_changes),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextDark
                )
                Text(
                    text = locString(R.string.desc_schedule_changes),
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
            Switch(
                checked = notifyChanges,
                onCheckedChange = onNotifyChangesChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentAmber)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Toggle 2: Reminders
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = locString(R.string.toggle_reminders),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextDark
                )
                Text(
                    text = locString(R.string.desc_reminders),
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
            Switch(
                checked = notifyReminders,
                onCheckedChange = onNotifyRemindersChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentAmber)
            )
        }

        AnimatedVisibility(
            visible = notifyReminders,
            enter = expandVertically(tween(220)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = locString(R.string.label_reminder_minutes), fontSize = 11.sp, color = TextMuted)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(InputBg, RoundedCornerShape(10.dp))
                        .border(1.dp, InputBorder, RoundedCornerShape(10.dp))
                        .padding(2.dp)
                ) {
                    val options = listOf(5, 10, 15, 30)
                    for (opt in options) {
                        val isSelected = opt == reminderMinutes
                        val bg = if (isSelected) AccentAmber else Color.Transparent
                        val textColor = if (isSelected) Color.White else TextDark

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg, RoundedCornerShape(8.dp))
                                .clickable { onReminderMinutesChange(opt) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = opt.toString(),
                                color = textColor,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Toggle 3: DND
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = locString(R.string.toggle_dnd),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextDark
                )
                Text(
                    text = if (dndEnabled && dndSilentMode) {
                        locString(R.string.desc_dnd_silent_active)
                    } else {
                        locString(R.string.desc_dnd)
                    },
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
            Switch(
                checked = dndEnabled,
                onCheckedChange = onDndEnabledChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentAmber)
            )
        }

        AnimatedVisibility(
            visible = dndEnabled,
            enter = expandVertically(tween(220)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TimePickerPill(time = dndStart, onTimeChange = onDndStartChange, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = "-", fontSize = 16.sp, color = TextMuted)
                    Spacer(modifier = Modifier.width(10.dp))
                    TimePickerPill(time = dndEnd, onTimeChange = onDndEndChange, modifier = Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Silent delivery toggle inside DND window
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = locString(R.string.toggle_dnd_silent),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextDark
                        )
                        Text(
                            text = locString(R.string.desc_dnd_silent),
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                    Switch(
                        checked = dndSilentMode,
                        onCheckedChange = onDndSilentModeChange,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentAmber)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Status 1: Notifications permission
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = if (isNotificationsAllowed) Icons.Default.Check else Icons.Default.Close,
                    contentDescription = null,
                    tint = if (isNotificationsAllowed) Color(0xFF2FB36B) else Color(0xFFE5484D),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isNotificationsAllowed) {
                        locString(R.string.status_notif_enabled)
                    } else {
                        locString(R.string.status_notif_disabled)
                    },
                    fontSize = 12.sp,
                    color = TextDark
                )
            }
            if (!isNotificationsAllowed) {
                Button(
                    onClick = onRequestNotificationsPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = InputBg),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.border(1.dp, InputBorder, RoundedCornerShape(8.dp))
                ) {
                    Text(locString(R.string.btn_enable), fontSize = 11.sp, color = TextDark)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Status 2: Exact Alarms permission
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = if (isExactAlarmsAllowed) Icons.Default.Check else Icons.Default.Close,
                    contentDescription = null,
                    tint = if (isExactAlarmsAllowed) Color(0xFF2FB36B) else Color(0xFFE5484D),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isExactAlarmsAllowed) {
                        locString(R.string.status_alarms_enabled)
                    } else {
                        locString(R.string.status_alarms_disabled)
                    },
                    fontSize = 12.sp,
                    color = TextDark
                )
            }
            if (!isExactAlarmsAllowed) {
                Button(
                    onClick = onRequestExactAlarmsPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = InputBg),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.border(1.dp, InputBorder, RoundedCornerShape(8.dp))
                ) {
                    Text(locString(R.string.btn_grant), fontSize = 11.sp, color = TextDark)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Status 3: Battery optimization status / prominent ColorOS warning
        if (isBatteryOptimizationIgnored) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color(0xFF2FB36B),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = locString(R.string.status_battery_ok),
                    fontSize = 12.sp,
                    color = TextDark
                )
            }
        } else {
            val warnShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(warnShape)
                    .background(Color(0xFFFEF2F2), warnShape)
                    .border(1.dp, Color(0xFFFCA5A5), warnShape)
                    .clickable(onClick = onOpenBatteryOptimization)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BatteryAlert,
                        contentDescription = null,
                        tint = Color(0xFFDC2626),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = locString(R.string.hint_battery),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF7F1D1D)
                    )
                }
                Button(
                    onClick = onOpenBatteryOptimization,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = locString(R.string.btn_open),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextDark
                    )
                }
            }
        }
    }
}

@Composable
fun TimePickerPill(
    time: String,
    onTimeChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val parts = time.split(":")
    val initialHour = parts.getOrNull(0)?.toIntOrNull() ?: 23
    val initialMinute = parts.getOrNull(1)?.toIntOrNull() ?: 0

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(InputBg, RoundedCornerShape(10.dp))
            .border(1.dp, InputBorder, RoundedCornerShape(10.dp))
            .clickable {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        onTimeChange("%02d:%02d".format(hour, minute))
                    },
                    initialHour,
                    initialMinute,
                    true
                ).show()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = time,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = TextDark
            )
            Icon(
                imageVector = Icons.Default.AccessTime,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataSourceCard(
    selectedMode: DataSourceMode,
    onModeSelect: (DataSourceMode) -> Unit,
    isComplete: Boolean = true,
    expanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    SettingsAccordionCard(
        title = locString(R.string.section_data_source),
        isComplete = isComplete,
        expanded = expanded,
        onToggle = onToggleExpanded,
        modifier = modifier
    ) {
        val options = listOf(
            DataSourceMode.AUTO to locString(R.string.source_mode_auto),
            DataSourceMode.UA_MONITOR to locString(R.string.source_mode_ua_monitor),
            DataSourceMode.YASNO to locString(R.string.source_mode_yasno),
            DataSourceMode.BACKUP to locString(R.string.source_mode_backup),
            DataSourceMode.CACHE to locString(R.string.source_mode_cache)
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            for ((mode, label) in options) {
                val isSelected = mode == selectedMode
                val chipBg = if (isSelected) AccentAmber else InputBg
                val chipTextColor = if (isSelected) Color.White else TextDark
                val chipBorderColor = if (isSelected) AccentAmber else InputBorder

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(chipBg, CircleShape)
                        .border(1.dp, chipBorderColor, CircleShape)
                        .clickable { onModeSelect(mode) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = chipTextColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val descRes = when (selectedMode) {
            DataSourceMode.AUTO -> R.string.source_mode_desc_auto
            DataSourceMode.UA_MONITOR -> R.string.source_mode_desc_ua_monitor
            DataSourceMode.YASNO -> R.string.source_mode_desc_yasno
            DataSourceMode.BACKUP -> R.string.source_mode_desc_backup
            DataSourceMode.CACHE -> R.string.source_mode_desc_cache
        }
        Text(
            text = locString(descRes),
            color = TextMuted,
            fontSize = 11.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageAndThemeCard(
    selectedLanguage: String,
    onLanguageChange: (String) -> Unit,
    selectedThemeMode: WidgetThemeMode,
    onThemeModeChange: (WidgetThemeMode) -> Unit,
    isComplete: Boolean = true,
    expanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    SettingsAccordionCard(
        title = locString(R.string.section_language),
        isComplete = isComplete,
        expanded = expanded,
        onToggle = onToggleExpanded,
        modifier = modifier
    ) {
        Text(
            text = locString(R.string.label_language),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = TextDark
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(InputBg, RoundedCornerShape(10.dp))
                .border(1.dp, InputBorder, RoundedCornerShape(10.dp))
                .padding(2.dp)
        ) {
            val options = listOf(
                "system" to locString(R.string.lang_system),
                "uk" to locString(R.string.lang_uk),
                "en" to locString(R.string.lang_en)
            )
            for ((code, label) in options) {
                val isSelected = code == selectedLanguage
                val bg = if (isSelected) AccentAmber else Color.Transparent
                val textColor = if (isSelected) Color.White else TextDark

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg, RoundedCornerShape(8.dp))
                        .clickable { onLanguageChange(code) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = ScreenBorder.copy(alpha = 0.7f), thickness = 1.dp)
        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = locString(R.string.label_widget_theme),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = TextDark
        )
        Spacer(modifier = Modifier.height(8.dp))

        val themeOptions = listOf(
            WidgetThemeMode.DYNAMIC to locString(R.string.theme_mode_dynamic),
            WidgetThemeMode.GRAY to locString(R.string.theme_mode_gray),
            WidgetThemeMode.YELLOW to locString(R.string.theme_mode_yellow),
            WidgetThemeMode.BLUE to locString(R.string.theme_mode_blue),
            WidgetThemeMode.SYSTEM to locString(R.string.theme_mode_system)
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            for ((mode, label) in themeOptions) {
                val isSelected = mode == selectedThemeMode
                val chipBg = if (isSelected) AccentAmber else InputBg
                val chipTextColor = if (isSelected) Color.White else TextDark
                val chipBorderColor = if (isSelected) AccentAmber else InputBorder

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(chipBg, CircleShape)
                        .border(1.dp, chipBorderColor, CircleShape)
                        .clickable { onThemeModeChange(mode) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ThemeModeSwatchDot(mode = mode, isSelected = isSelected)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        color = chipTextColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val descRes = when (selectedThemeMode) {
            WidgetThemeMode.DYNAMIC -> R.string.theme_mode_desc_dynamic
            WidgetThemeMode.GRAY -> R.string.theme_mode_desc_gray
            WidgetThemeMode.YELLOW -> R.string.theme_mode_desc_yellow
            WidgetThemeMode.BLUE -> R.string.theme_mode_desc_blue
            WidgetThemeMode.SYSTEM -> R.string.theme_mode_desc_system
        }
        Text(
            text = locString(descRes),
            color = TextMuted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun ThemeModeSwatchDot(
    mode: WidgetThemeMode,
    isSelected: Boolean
) {
    val ringColor = if (isSelected) Color.White.copy(alpha = 0.85f) else Color(0xFFBDB5A0)
    when (mode) {
        WidgetThemeMode.DYNAMIC -> {
            Row(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .border(1.dp, ringColor, CircleShape)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(Color(0xFFFFD86B))
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(Color(0xFF1E1B3A))
                )
            }
        }
        WidgetThemeMode.GRAY -> {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD1D5DB), CircleShape)
                    .border(1.dp, if (isSelected) ringColor else Color(0xFF6B7280), CircleShape)
            )
        }
        WidgetThemeMode.YELLOW -> {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFFEFB8), CircleShape)
                    .border(1.dp, if (isSelected) ringColor else Color(0xFFE0B43A), CircleShape)
            )
        }
        WidgetThemeMode.BLUE -> {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1B3A), CircleShape)
                    .border(1.dp, if (isSelected) ringColor else Color(0xFF4A4E78), CircleShape)
            )
        }
        WidgetThemeMode.SYSTEM -> {
            Row(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .border(1.dp, ringColor, CircleShape)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(Color(0xFFFFFDF7))
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(Color(0xFF2B2D42))
                )
            }
        }
    }
}

enum class FooterModal {
    DATA_SOURCES,
    EASTER_EGG
}

/**
 * Animated split Reset / Save action row:
 * - Smoothly reveals an outlined amber "Скинути" pill button on the left when [hasUnsavedChanges] is true;
 *   "Скинути" highlights with solid amber fill while pressed.
 * - Solid amber "Зберегти" pill button on the right (expands to full width when [hasUnsavedChanges] is false).
 */
@Composable
fun AnimatedSaveResetBar(
    isSaveEnabled: Boolean,
    hasUnsavedChanges: Boolean,
    onSave: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = hasUnsavedChanges,
            enter = expandHorizontally(tween(220)) + fadeIn(tween(180)),
            exit = shrinkHorizontally(tween(180)) + fadeOut(tween(140))
        ) {
            val resetInteraction = remember { MutableInteractionSource() }
            val isPressed by resetInteraction.collectIsPressedAsState()
            val resetBg by animateColorAsState(
                targetValue = if (isPressed) AccentAmber else Color.Transparent,
                animationSpec = tween(durationMillis = 100),
                label = "resetBtnBg"
            )
            val resetShape = CircleShape

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .widthIn(min = 112.dp)
                        .clip(resetShape)
                        .background(resetBg, resetShape)
                        .border(1.5.dp, AccentAmber, resetShape)
                        .clickable(
                            interactionSource = resetInteraction,
                            indication = null,
                            onClick = onReset
                        )
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = locString(R.string.btn_reset_draft),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDark,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
            }
        }

        Button(
            onClick = onSave,
            enabled = isSaveEnabled,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentAmber,
                contentColor = TextDark,
                disabledContainerColor = AccentAmber.copy(alpha = 0.4f),
                disabledContentColor = TextDark.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
        ) {
            Text(
                text = locString(R.string.btn_save),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
                maxLines = 1
            )
        }
    }
}

/**
 * Elevated floating wrapper for [AnimatedSaveResetBar], anchored near the bottom
 * of the viewport above the settings spoilers whenever there are unsaved changes.
 */
@Composable
fun FloatingSaveResetBar(
    isSaveEnabled: Boolean,
    onSave: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barShape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 10.dp, shape = barShape, clip = false)
            .background(CardBg, barShape)
            .border(1.5.dp, CardBorder, barShape)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        AnimatedSaveResetBar(
            isSaveEnabled = isSaveEnabled,
            hasUnsavedChanges = true,
            onSave = onSave,
            onReset = onReset
        )
    }
}

@Composable
fun CompactFooter(
    formattedUpdatedAt: String,
    appUpdateState: AppUpdateUiState,
    onUpdateClick: () -> Unit,
    isVersionGestureEnabled: Boolean,
    onDataClick: () -> Unit,
    onVersionTap: () -> Unit,
    onEasterEggClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Data-updated timestamp line above the divider
        if (formattedUpdatedAt.isNotBlank()) {
            Text(
                text = "${locString(R.string.schedule_updated_label)} $formattedUpdatedAt",
                fontSize = 11.5.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // 2. Thin horizontal divider
        HorizontalDivider(
            color = ScreenBorder,
            thickness = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Compact centered wrap-content GitHub update pill button
        GitHubUpdateSettingsButton(
            state = appUpdateState,
            onClick = onUpdateClick
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 4. Bottom metadata links line ("Дані · Версія 1.1.8 · Де світло?")
        val versionInteraction = remember { MutableInteractionSource() }
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = locString(R.string.footer_data),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDataClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
            Text(
                text = "•",
                fontSize = 12.sp,
                color = TextMuted.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Text(
                text = locString(R.string.app_version, BuildConfig.VERSION_NAME),
                fontSize = 12.sp,
                color = TextMuted,
                modifier = Modifier
                    .clickable(
                        enabled = isVersionGestureEnabled,
                        interactionSource = versionInteraction,
                        indication = null,
                        onClick = onVersionTap
                    )
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
            Text(
                text = "•",
                fontSize = 12.sp,
                color = TextMuted.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Text(
                text = locString(R.string.footer_where_light),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onEasterEggClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun FooterModalOverlay(
    activeModal: FooterModal?,
    onCheckForUpdates: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var displayedModal by remember { mutableStateOf<FooterModal?>(null) }
    LaunchedEffect(activeModal) {
        if (activeModal != null) {
            displayedModal = activeModal
        }
    }

    BackHandler(enabled = activeModal != null) {
        onDismiss()
    }

    val isVisible = activeModal != null

    Box(modifier = Modifier.fillMaxSize()) {
        // Dimmed backdrop scrim
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180))
        ) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Centered animated modal card
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.92f, animationSpec = tween(220)),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.94f, animationSpec = tween(180)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val modalInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .clickable(
                        interactionSource = modalInteraction,
                        indication = null,
                        onClick = {}
                    )
            ) {
                when (displayedModal) {
                    FooterModal.DATA_SOURCES -> DataSourcesModalCard(
                        onCheckForUpdates = {
                            onDismiss()
                            onCheckForUpdates()
                        },
                        onDismiss = onDismiss
                    )
                    FooterModal.EASTER_EGG -> EasterEggWebpModalCard(onDismiss = onDismiss)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun DataSourcesModalCard(
    onCheckForUpdates: () -> Unit,
    onDismiss: () -> Unit
) {
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 14.dp, shape = cardShape, clip = false)
            .background(Color(0xFFFFFDF7), cardShape)
            .border(1.dp, Color(0xFFE5DEC9), cardShape)
            .padding(20.dp)
    ) {
        Text(
            text = locString(R.string.data_dialog_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = TextDark
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = locString(R.string.data_dialog_body),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = TextDark.copy(alpha = 0.88f)
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onCheckForUpdates,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = InputBg,
                    contentColor = TextDark
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                modifier = Modifier.border(1.dp, InputBorder, RoundedCornerShape(20.dp))
            ) {
                Text(
                    text = locString(R.string.update_btn_check),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextDark
                )
            }
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentAmber,
                    contentColor = TextDark
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp)
            ) {
                Text(
                    text = locString(R.string.btn_got_it),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextDark
                )
            }
        }
    }
}

@Composable
private fun EasterEggWebpModalCard(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val imageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }
    val cardShape = RoundedCornerShape(20.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 16.dp, shape = cardShape, clip = false)
            .background(Color(0xFF1A1814), cardShape)
            .border(1.dp, Color(0xFFE5DEC9).copy(alpha = 0.7f), cardShape)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(R.raw.easter_egg_explosion)
                    .size(Size.ORIGINAL)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = locString(R.string.footer_where_light),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = locString(R.string.debug_close),
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
