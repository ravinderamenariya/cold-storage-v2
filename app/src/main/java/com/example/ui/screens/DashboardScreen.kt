package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.VisionXTheme
import com.example.data.model.AlertItem
import com.example.data.model.ChamberData
import com.example.data.model.ConnectionMode
import com.example.data.model.Crate
import com.example.data.model.PowerData
import com.example.ui.AppDestination
import com.example.ui.components.AlertCard
import com.example.ui.components.ColdStorageLocationMapCard
import com.example.ui.components.CrateCard
import com.example.ui.components.FarmerDashboardCard
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.VisionXHeader
import com.example.ui.components.WeatherConnectionCard
import com.example.ui.theme.VxTheme
import com.example.util.AppTranslations
import com.example.util.IndianLanguage
import com.example.util.UserLocationInfo

/**
 * Clean, minimal, and uncluttered Dashboard Screen.
 * Shows only the core essentials: Status & Readings, Direct Controls,
 * Voice AI Assistant, and Recent Crates & Alerts.
 */
@Composable
fun DashboardScreen(
    chamber1: ChamberData,
    chamber2: ChamberData,
    outsideTemp: Double,
    outsideHumidity: Double,
    gasStatus: String,
    ch1GasPpm: Double = 0.0,
    ch2GasPpm: Double = 0.0,
    airQuality: String,
    powerData: PowerData,
    coolingActive: Boolean = true,
    fansActive: Boolean = true,
    deviceConnected: Boolean = false,
    syncStatus: String = "Connecting to Cloud...",
    lastUpdatedTime: Long = 0L,
    onRefreshPi: () -> Unit = {},
    onToggleCooling: (Boolean) -> Unit = {},
    onToggleFans: (Boolean) -> Unit = {},
    crates: List<Crate>,
    alerts: List<AlertItem>,
    isOnline: Boolean,
    connectionMode: ConnectionMode,
    onNavigate: (AppDestination) -> Unit,
    onCrateClick: (String) -> Unit,
    onAlertClick: (String) -> Unit,
    onDismissAlert: (String) -> Unit,
    selectedLanguage: IndianLanguage = IndianLanguage.HINDI,
    isFarmerMode: Boolean = true,
    onToggleFarmerMode: () -> Unit = {},
    onSelectLanguage: (IndianLanguage) -> Unit = {},
    onSpeakStatus: () -> Unit = {},
    onSpeakText: (String) -> Unit = {},
    onOpenVoiceAssistant: () -> Unit = {},
    currentLocation: UserLocationInfo = UserLocationInfo("Udaipur", "Rajasthan", "Krishi Upaj Mandi Samiti, Savina, Udaipur", 0.96f, 24.5854, 73.7125),
    onOpenLocationSheet: () -> Unit = {},
    onCheckWeatherConnection: () -> String = { "Weather Connection OK: Station Online" },
    modifier: Modifier = Modifier
) {
    var showLanguageDialog by remember { mutableStateOf(false) }

    val isAllSafe = chamber1.status == "Normal" && chamber2.status == "Normal"

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguage = selectedLanguage,
            onSelectLanguage = onSelectLanguage,
            onDismiss = { showLanguageDialog = false }
        )
    }

    Scaffold(
        topBar = {
            VisionXHeader(
                title = AppTranslations.get("app_title", selectedLanguage),
                subtitle = AppTranslations.get("app_subtitle", selectedLanguage),
                isOnline = isOnline,
                showBack = false,
                language = selectedLanguage,
                onLanguageClick = { showLanguageDialog = true },
                onSpeakStatusClick = onSpeakStatus,
                onProfileClick = { onNavigate(AppDestination.SETTINGS) }
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            val isWide = maxWidth >= 720.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isWide) 24.dp else 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Location & Regional Market Price Banner
                item {
                    Surface(
                        onClick = onOpenLocationSheet,
                        shape = RoundedCornerShape(14.dp),
                        color = VxTheme.surfaceBlue,
                        border = BorderStroke(1.dp, VxTheme.borderBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_location_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = "Location",
                                    tint = VxTheme.primaryBlue,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "📍 ${currentLocation.cityName}, ${currentLocation.stateName}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = VxTheme.textPrimary
                                    )
                                    Text(
                                        text = "मंडी: ${currentLocation.nearestMandi}",
                                        fontSize = 11.sp,
                                        color = VxTheme.textSecondary
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = VxTheme.primaryBlue,
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Text(
                                    text = "बदलें (Change)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Live Raspberry Pi 5 Firebase Telemetry Card
                item {
                    RaspberryPiLiveTelemetryCard(
                        chamber1 = chamber1,
                        chamber2 = chamber2,
                        outsideTemp = outsideTemp,
                        outsideHumidity = outsideHumidity,
                        ch1GasPpm = ch1GasPpm,
                        ch2GasPpm = ch2GasPpm,
                        coolingActive = coolingActive,
                        deviceConnected = deviceConnected,
                        syncStatus = syncStatus,
                        lastUpdatedTime = lastUpdatedTime,
                        onRefresh = onRefreshPi
                    )
                }

                // Spoilage Risk Alert Banner (triggers when live temp > 8.0 or gas elevated)
                val isSpoilageRisk = deviceConnected && (
                    chamber1.currentTemp > 8.0 ||
                    chamber2.currentTemp > 8.0 ||
                    gasStatus.contains("Elevated", ignoreCase = true) ||
                    gasStatus.contains("Warning", ignoreCase = true)
                )
                if (isSpoilageRisk) {
                    item {
                        com.example.ui.components.SpoilageRiskAlertBanner(
                            chamber1Temp = chamber1.currentTemp,
                            chamber2Temp = chamber2.currentTemp,
                            gasStatus = gasStatus,
                            onTriggerVentilation = {
                                onToggleFans(true)
                            }
                        )
                    }
                }

                // 1. Primary Clean Status & Control Hub (All-in-one minimal hero card)
                item {
                    FarmerDashboardCard(
                        c1Temp = chamber1.currentTemp,
                        c2Temp = chamber2.currentTemp,
                        batteryPercent = powerData.batteryPercent,
                        solarWatts = powerData.solarInputWatts,
                        cratesCount = crates.size,
                        coolingActive = coolingActive,
                        fansActive = fansActive,
                        isAllSafe = isAllSafe,
                        selectedLanguage = selectedLanguage,
                        isFarmerMode = isFarmerMode,
                        onToggleFarmerMode = onToggleFarmerMode,
                        onToggleCooling = onToggleCooling,
                        onToggleFans = onToggleFans,
                        onSpeakStatus = onSpeakStatus,
                        onSpeakCard = onSpeakText,
                        onOpenVoiceAssistant = onOpenVoiceAssistant
                    )
                }

                // 2. Chamber Stored Produce Overview (Chamber 1 & Chamber 2 Crops Breakdown)
                item {
                    val c1Crates = crates.filter { it.chamber.contains("1", ignoreCase = true) }
                    val c2Crates = crates.filter { it.chamber.contains("2", ignoreCase = true) }
                    com.example.ui.components.ChamberProduceStockCard(
                        chamber1Crates = c1Crates,
                        chamber2Crates = c2Crates,
                        selectedLanguage = selectedLanguage,
                        onSpeakStock = onSpeakText
                    )
                }

                // 3. Active Crates Section (Clean preview of 2 items)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppTranslations.get("nav_crates", selectedLanguage),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = VxTheme.textPrimary
                        )
                        TextButton(
                            onClick = { onNavigate(AppDestination.CRATES) },
                            modifier = Modifier.testTag("view_all_crates_button")
                        ) {
                            Text(
                                text = "सभी देखें (View All)",
                                color = VxTheme.primaryBlue,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                val recentCrates = crates.take(2)
                items(recentCrates, key = { it.id }) { crate ->
                    CrateCard(
                        crate = crate,
                        onClick = { onCrateClick(crate.id) }
                    )
                }

                // 3. Recent Alerts Section (Clean preview of 1-2 items)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppTranslations.get("nav_alerts", selectedLanguage),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = VxTheme.textPrimary
                        )
                        TextButton(
                            onClick = { onNavigate(AppDestination.ALERTS) },
                            modifier = Modifier.testTag("view_all_alerts_button")
                        ) {
                            Text(
                                text = "सभी देखें (View All)",
                                color = VxTheme.primaryBlue,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                val topAlerts = alerts.take(2)
                items(topAlerts, key = { it.id }) { alert ->
                    AlertCard(
                        alert = alert,
                        onMarkAsRead = { onAlertClick(alert.id) },
                        onDismiss = { onDismissAlert(alert.id) }
                    )
                }

                // GOOGLE MAPS PREVIEW: WHERE IS MY COLD STORAGE
                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    ColdStorageLocationMapCard(
                        currentLocation = currentLocation,
                        storageName = "GREENCOLD Smart Storage Unit"
                    )
                }

                // WEATHER & SENSOR CONNECTION STATUS
                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    WeatherConnectionCard(
                        outsideTemp = outsideTemp,
                        outsideHumidity = outsideHumidity,
                        connectionStatus = if (isOnline) "ONLINE (Station Linked)" else "ONLINE (Sensor Active)",
                        onCheckWeatherConnection = onCheckWeatherConnection
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun RaspberryPiLiveTelemetryCard(
    chamber1: ChamberData,
    chamber2: ChamberData,
    outsideTemp: Double,
    outsideHumidity: Double,
    ch1GasPpm: Double,
    ch2GasPpm: Double,
    coolingActive: Boolean,
    deviceConnected: Boolean,
    syncStatus: String,
    lastUpdatedTime: Long,
    onRefresh: () -> Unit
) {
    val timeText = remember(lastUpdatedTime, deviceConnected) {
        if (deviceConnected && lastUpdatedTime > 0L) {
            SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(lastUpdatedTime))
        } else {
            "Waiting..."
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.5.dp,
            color = if (deviceConnected) VxTheme.borderGreen else VxTheme.borderWarning
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("raspberry_pi_live_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (deviceConnected) VxTheme.surfaceGreen else VxTheme.surfaceWarning,
                        modifier = Modifier.size(36.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.DeveloperBoard,
                                contentDescription = "Raspberry Pi 5",
                                tint = if (deviceConnected) VxTheme.emerald else VxTheme.warningDark,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (deviceConnected) VxTheme.emerald else VxTheme.warningAmber)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (deviceConnected) "Raspberry Pi 5 LIVE" else "Raspberry Pi 5",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (deviceConnected) VxTheme.emeraldDark else VxTheme.warningDark
                            )
                        }
                        Text(
                            text = if (deviceConnected) "$syncStatus • $timeText" else syncStatus,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("dashboard_pi_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Raspberry Pi Data",
                        tint = VxTheme.primaryBlue
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Chamber 1 & Chamber 2 Live Metrics Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PiMiniSensorTile(
                    title = "Chamber 1",
                    tempText = if (deviceConnected) "${chamber1.currentTemp}°C" else "--",
                    subText = if (deviceConnected) "${chamber1.humidity.toInt()}% RH • ${ch1GasPpm.toInt()} PPM" else "Waiting for Pi",
                    badgeText = if (chamber1.fanActive) "FAN 1 ON" else "FAN 1 OFF",
                    isActive = chamber1.fanActive,
                    modifier = Modifier.weight(1f)
                )
                PiMiniSensorTile(
                    title = "Chamber 2",
                    tempText = if (deviceConnected) "${chamber2.currentTemp}°C" else "--",
                    subText = if (deviceConnected) "${chamber2.humidity.toInt()}% RH • ${ch2GasPpm.toInt()} PPM" else "Waiting for Pi",
                    badgeText = if (chamber2.fanActive) "FAN 2 ON" else "FAN 2 OFF",
                    isActive = chamber2.fanActive,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Outside Ambient & Cooling Bar
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = VxTheme.surfaceSubtle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (deviceConnected) {
                            "Outside: ${outsideTemp}°C • ${outsideHumidity.toInt()}% RH"
                        } else {
                            "Firebase RTDB: /raspberry_pi.json"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (coolingActive) VxTheme.surfaceGreen else VxTheme.surfaceWarning
                    ) {
                        Text(
                            text = if (coolingActive) "Cooling ON" else "Cooling OFF",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (coolingActive) VxTheme.emeraldDark else VxTheme.warningDark,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PiMiniSensorTile(
    title: String,
    tempText: String,
    subText: String,
    badgeText: String,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = VxTheme.surfaceSubtle,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = badgeText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) VxTheme.emeraldDark else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tempText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subText,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@PreviewLightDark
@Composable
fun DashboardScreenPreview() {
    VisionXTheme {
        DashboardScreen(
            chamber1 = ChamberData("Chamber 1", 12.0, 12.0, 85.0, 85.0, "Normal"),
            chamber2 = ChamberData("Chamber 2", 4.0, 4.0, 90.0, 90.0, "Normal"),
            outsideTemp = 28.0,
            outsideHumidity = 60.0,
            gasStatus = "Safe",
            airQuality = "Good",
            powerData = PowerData(450.0, 78, 12.5, 8.2, 32.0, true, false, "Solar Primary"),
            crates = emptyList(),
            alerts = emptyList(),
            isOnline = true,
            connectionMode = ConnectionMode.DEMO,
            onNavigate = {},
            onCrateClick = {},
            onAlertClick = {},
            onDismissAlert = {}
        )
    }
}
