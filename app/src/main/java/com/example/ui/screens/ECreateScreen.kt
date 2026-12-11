package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.VisionXHeader
import com.example.ui.theme.VxTheme
import com.example.util.IndianLanguage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated 'e-create' (ESP32 Node) Screen with pure LIVE dual MQ Sensors from Firebase.
 * Threshold logic for each sensor:
 * > 250 -> Red Alert
 * <= 250 -> Normal
 */
@Composable
fun ECreateScreen(
    esp32GasLevel1: Double,
    esp32GasLevel2: Double,
    esp32Connected: Boolean,
    esp32LastUpdated: Long,
    esp32StatusText: String,
    esp32Sensor1Label: String = "mq1_gas",
    esp32Sensor2Label: String = "mq2_gas",
    esp32DetectedPaths: String = "",
    firebaseRtdbUrl: String,
    onRefreshEsp32: () -> Unit = {},
    onUpdateFirebaseUrl: (String) -> Unit,
    isOnline: Boolean = true,
    selectedLanguage: IndianLanguage = IndianLanguage.HINDI,
    onLanguageClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAlert1 = esp32Connected && esp32GasLevel1 > 250.0
    val isAlert2 = esp32Connected && esp32GasLevel2 > 250.0
    val anyAlert = isAlert1 || isAlert2

    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    var showUrlEditor by remember { mutableStateOf(false) }
    var urlInput by remember(firebaseRtdbUrl) { mutableStateOf(firebaseRtdbUrl) }

    val formattedTime = remember(esp32LastUpdated) {
        if (esp32LastUpdated > 0L) {
            SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(esp32LastUpdated))
        } else {
            "Not received yet"
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "e_create_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = if (anyAlert) 0.45f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val bannerBg = when {
        anyAlert -> VxTheme.surfaceDanger
        esp32Connected -> VxTheme.surfaceGreen
        else -> VxTheme.surfaceWarning
    }
    val bannerBorder = when {
        anyAlert -> VxTheme.errorRed.copy(alpha = pulseAlpha)
        esp32Connected -> VxTheme.borderGreen
        else -> VxTheme.borderWarning
    }
    val bannerAccent = when {
        anyAlert -> VxTheme.errorRed
        esp32Connected -> VxTheme.emerald
        else -> VxTheme.warningDark
    }

    Scaffold(
        topBar = {
            VisionXHeader(
                title = "e-create (ESP32 Live)",
                subtitle = "Live Dual MQ Gas Sensors • Firebase Cloud",
                isOnline = isOnline,
                showBack = false,
                language = selectedLanguage,
                onLanguageClick = onLanguageClick,
                onSpeakStatusClick = {},
                onProfileClick = onProfileClick
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Live Connection & Alert Status Banner
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("e_create_banner"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = bannerBg),
                    border = BorderStroke(2.dp, bannerBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(bannerAccent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    anyAlert -> Icons.Default.Error
                                    esp32Connected -> Icons.Default.CheckCircle
                                    else -> Icons.Default.HourglassTop
                                },
                                contentDescription = "ESP32 Live Status",
                                tint = bannerAccent,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    anyAlert -> "RED ALERT: High Gas (>250 PPM)"
                                    esp32Connected -> "ESP32 LIVE: Air Quality Normal"
                                    else -> "Waiting for ESP32 Live Data..."
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = bannerAccent
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (esp32Connected) {
                                    "$esp32StatusText • Updated $formattedTime"
                                } else {
                                    "$esp32StatusText • Threshold: >250 Red Alert"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefreshEsp32,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("esp32_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh ESP32 Live Data",
                                tint = bannerAccent
                            )
                        }
                    }
                }
            }

            // 2. Dual MQ Sensors Side-by-Side Live Cards
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MqSensorLiveCard(
                        title = "MQ Sensor 1",
                        keyName = esp32Sensor1Label,
                        gasLevel = esp32GasLevel1,
                        isConnected = esp32Connected,
                        isAlert = isAlert1,
                        pulseAlpha = pulseAlpha,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mq_sensor_1_card")
                    )

                    MqSensorLiveCard(
                        title = "MQ Sensor 2",
                        keyName = esp32Sensor2Label,
                        gasLevel = esp32GasLevel2,
                        isConnected = esp32Connected,
                        isAlert = isAlert2,
                        pulseAlpha = pulseAlpha,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mq_sensor_2_card")
                    )
                }
            }

            // 3. Threshold Reference Strip
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(VxTheme.emerald)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Normal: <= 250 PPM",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(VxTheme.errorRed)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Red Alert: > 250 PPM",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VxTheme.errorRed
                            )
                        }
                    }
                }
            }

            // 4. Firebase Cloud Endpoint & Optional Project URL Switcher
            item {
                val esp32Endpoint = "${firebaseRtdbUrl.trimEnd('/')}/esp32.json"

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("esp32_firebase_config_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CloudQueue,
                                    contentDescription = "Firebase Cloud",
                                    tint = VxTheme.primaryBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "ESP32 Firebase Cloud Link",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Send HTTP PATCH / PUT to /esp32.json",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            TextButton(
                                onClick = { showUrlEditor = !showUrlEditor },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_firebase_url_editor")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Change Firebase URL",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (showUrlEditor) "Close" else "Change URL",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Active Endpoint Display with Copy
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = VxTheme.surfaceSubtle,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = esp32Endpoint,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = VxTheme.primaryBlue,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (esp32DetectedPaths.isNotBlank()) esp32DetectedPaths else "Auto-detects /esp32, /e_creat, or any MQ key",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (esp32Connected) VxTheme.emeraldDark else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(esp32Endpoint))
                                        Toast.makeText(context, "ESP32 Firebase URL copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("copy_esp32_endpoint_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy ESP32 Firebase Endpoint",
                                        tint = VxTheme.primaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Optional Custom Firebase Realtime Database URL Switcher
                        AnimatedVisibility(visible = showUrlEditor) {
                            Column(modifier = Modifier.padding(top = 12.dp)) {
                                OutlinedTextField(
                                    value = urlInput,
                                    onValueChange = { urlInput = it },
                                    label = { Text("Firebase Realtime Database URL") },
                                    placeholder = { Text("https://your-project-default-rtdb.firebasedatabase.app") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = VxTheme.primaryBlue,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("firebase_rtdb_url_input")
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Button(
                                    onClick = {
                                        val clean = urlInput.trim().trimEnd('/')
                                        if (clean.startsWith("https://")) {
                                            onUpdateFirebaseUrl(clean)
                                            showUrlEditor = false
                                            Toast.makeText(context, "Connected to new Firebase URL", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "URL must start with https://", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = VxTheme.primaryBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("save_firebase_url_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeveloperBoard,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Save & Connect Firebase DB",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun MqSensorLiveCard(
    title: String,
    keyName: String,
    gasLevel: Double,
    isConnected: Boolean,
    isAlert: Boolean,
    pulseAlpha: Float,
    modifier: Modifier = Modifier
) {
    val cardBg = when {
        isAlert -> VxTheme.surfaceDanger
        isConnected -> VxTheme.surfaceBlue
        else -> MaterialTheme.colorScheme.surface
    }
    val cardBorder = when {
        isAlert -> VxTheme.errorRed.copy(alpha = pulseAlpha)
        isConnected -> VxTheme.borderBlue
        else -> MaterialTheme.colorScheme.outline
    }
    val gaugeColor = when {
        isAlert -> VxTheme.errorRed
        isConnected -> VxTheme.primaryBlue
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeColor = when {
        isAlert -> VxTheme.errorRed
        isConnected -> VxTheme.emerald
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val progress = if (isConnected) (gasLevel / 500.0).toFloat().coerceIn(0f, 1f) else 0f

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(2.dp, cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isConnected) "Live • $keyName" else "Waiting • $keyName",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(gaugeColor),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isConnected) "${gasLevel.toInt()}" else "--",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "PPM",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (isAlert) VxTheme.errorRed else VxTheme.emerald,
                trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = badgeColor
            ) {
                Text(
                    text = when {
                        !isConnected -> "WAITING"
                        isAlert -> "RED ALERT (>250)"
                        else -> "NORMAL (<=250)"
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
