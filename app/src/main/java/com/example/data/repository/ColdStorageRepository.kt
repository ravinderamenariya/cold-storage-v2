package com.example.data.repository

import com.example.data.local.AlertDao
import com.example.data.local.CrateDao
import com.example.data.local.SensorReadingDao
import com.example.data.model.AlertItem
import com.example.data.model.AlertSeverity
import com.example.data.model.ChamberData
import com.example.data.model.ConnectionMode
import com.example.data.model.Crate
import com.example.data.model.CrateStatus
import com.example.data.model.PowerData
import com.example.data.model.SensorNodeStatus
import com.example.data.model.SensorReading
import com.example.data.model.IndianAgriProduce
import com.example.data.model.ShelfLifePrediction
import com.example.data.remote.AgriMarketPriceService
import com.example.data.remote.RaspberryPiApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class ColdStorageRepository(
    private val crateDao: CrateDao,
    private val sensorReadingDao: SensorReadingDao,
    private val alertDao: AlertDao,
    private val coroutineScope: CoroutineScope,
    private val firestoreDatabaseId: String = "ai-studio-android-visionx-dbd30b47-125c-4cd8-96e8-88fcfa107542"
) {
    // Current connection mode & settings
    private val _connectionMode = MutableStateFlow(ConnectionMode.CLOUD_SYNC)
    val connectionMode: StateFlow<ConnectionMode> = _connectionMode.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _syncStatus = MutableStateFlow("Connecting to Cloud...")
    val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

    private val _deviceConnected = MutableStateFlow(false)
    val deviceConnected: StateFlow<Boolean> = _deviceConnected.asStateFlow()

    private val _raspberryPiHost = MutableStateFlow("http://10.190.234.170:5000/")
    val raspberryPiHost: StateFlow<String> = _raspberryPiHost.asStateFlow()

    private val _firebaseRtdbUrl = MutableStateFlow("https://gen-lang-client-0457344020-default-rtdb.asia-southeast1.firebasedatabase.app")
    val firebaseRtdbUrl: StateFlow<String> = _firebaseRtdbUrl.asStateFlow()

    // Live Telemetry states (Initialized to unavailable/disconnected until actual API response)
    private val _chamber1 = MutableStateFlow(ChamberData("Chamber 1", 0.0, 12.0, 0.0, 65.0, "Disconnected", false, false, false))
    val chamber1: StateFlow<ChamberData> = _chamber1.asStateFlow()

    private val _chamber2 = MutableStateFlow(ChamberData("Chamber 2", 0.0, 4.0, 0.0, 60.0, "Disconnected", false, false, false))
    val chamber2: StateFlow<ChamberData> = _chamber2.asStateFlow()

    private val _outsideTemp = MutableStateFlow(0.0)
    val outsideTemp: StateFlow<Double> = _outsideTemp.asStateFlow()

    private val _outsideHumidity = MutableStateFlow(0.0)
    val outsideHumidity: StateFlow<Double> = _outsideHumidity.asStateFlow()

    private val _gasStatus = MutableStateFlow("Unknown")
    val gasStatus: StateFlow<String> = _gasStatus.asStateFlow()

    private val _ch1GasPpm = MutableStateFlow(0.0)
    val ch1GasPpm: StateFlow<Double> = _ch1GasPpm.asStateFlow()

    private val _ch2GasPpm = MutableStateFlow(0.0)
    val ch2GasPpm: StateFlow<Double> = _ch2GasPpm.asStateFlow()

    private val _airQuality = MutableStateFlow("Unknown")
    val airQuality: StateFlow<String> = _airQuality.asStateFlow()

    // Live ESP32 (e-create) Dual MQ Sensor states (starts at 0 until live data arrives from Firebase)
    private val _esp32GasLevel1 = MutableStateFlow(0.0)
    val esp32GasLevel1: StateFlow<Double> = _esp32GasLevel1.asStateFlow()

    private val _esp32GasLevel2 = MutableStateFlow(0.0)
    val esp32GasLevel2: StateFlow<Double> = _esp32GasLevel2.asStateFlow()

    private val _esp32Connected = MutableStateFlow(false)
    val esp32Connected: StateFlow<Boolean> = _esp32Connected.asStateFlow()

    private val _esp32LastUpdated = MutableStateFlow(0L)
    val esp32LastUpdated: StateFlow<Long> = _esp32LastUpdated.asStateFlow()

    private val _esp32StatusText = MutableStateFlow("Waiting for ESP32 live data...")
    val esp32StatusText: StateFlow<String> = _esp32StatusText.asStateFlow()

    private val _esp32Sensor1Label = MutableStateFlow("mq1_gas")
    val esp32Sensor1Label: StateFlow<String> = _esp32Sensor1Label.asStateFlow()

    private val _esp32Sensor2Label = MutableStateFlow("mq2_gas")
    val esp32Sensor2Label: StateFlow<String> = _esp32Sensor2Label.asStateFlow()

    private val _esp32DetectedPaths = MutableStateFlow("Scanning Firebase Realtime DB...")
    val esp32DetectedPaths: StateFlow<String> = _esp32DetectedPaths.asStateFlow()

    fun refreshEsp32Now() {
        coroutineScope.launch(Dispatchers.IO) {
            _esp32StatusText.value = "Refreshing from Firebase..."
            pollFirebaseRtdbRest()
        }
    }

    fun updateFirebaseRtdbUrl(newUrl: String) {
        val clean = newUrl.trim().trimEnd('/')
        if (clean.isBlank() || !clean.startsWith("https://")) return
        _firebaseRtdbUrl.value = clean
        stopFirestoreSync()
        startFirestoreSync()
        coroutineScope.launch(Dispatchers.IO) {
            pollFirebaseRtdbRest()
        }
    }

    private val _powerData = MutableStateFlow(PowerData(solarInputWatts = 0.0, batteryPercent = 0, isCharging = false))
    val powerData: StateFlow<PowerData> = _powerData.asStateFlow()

    private val _lastUpdatedTime = MutableStateFlow(System.currentTimeMillis())
    val lastUpdatedTime: StateFlow<Long> = _lastUpdatedTime.asStateFlow()


    private val _coolingActive = MutableStateFlow(true)
    val coolingActive: StateFlow<Boolean> = _coolingActive.asStateFlow()

    private val _fansActive = MutableStateFlow(true)
    val fansActive: StateFlow<Boolean> = _fansActive.asStateFlow()

    private val _sensorNodes = MutableStateFlow(
        listOf(
            SensorNodeStatus("DHT11", "Chamber 1", true),
            SensorNodeStatus("DHT11", "Chamber 2", true),
            SensorNodeStatus("DHT11", "Outside", true),
            SensorNodeStatus("MQ-2", "Gas 1", true),
            SensorNodeStatus("MQ-2", "Gas 2", true),
            SensorNodeStatus("TFT Display", "Cabinet", true)
        )
    )
    val sensorNodes: StateFlow<List<SensorNodeStatus>> = _sensorNodes.asStateFlow()

    // Data streams from local Room DB
    val allCrates: Flow<List<Crate>> = crateDao.getAllCrates()
    val allAlerts: Flow<List<AlertItem>> = alertDao.getAllAlerts()
    val unreadAlertsCount: Flow<Int> = alertDao.getUnreadCount()
    val recentReadings: Flow<List<SensorReading>> = sensorReadingDao.getRecentReadings(100)

    private val agriMarketService = AgriMarketPriceService(alertDao, coroutineScope)
    val marketProduces: StateFlow<List<IndianAgriProduce>> = agriMarketService.produces

    private val rtdbHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private var raspberryPiApi: RaspberryPiApi? = null
    private var simulationStep = 0
    private var lastSnapshotRecordedMs = 0L

    init {
        initRetrofit()
        coroutineScope.launch(Dispatchers.IO) {
            seedInitialDatabaseIfEmpty()
            if (_connectionMode.value == ConnectionMode.CLOUD_SYNC) {
                startFirestoreSync()
                pollFirebaseRtdbRest()
            }
            startTelemetryLoop()
        }
    }

    private fun initRetrofit() {
        try {
            val okHttpClient = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(_raspberryPiHost.value)
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create())
                .build()

            raspberryPiApi = retrofit.create(RaspberryPiApi::class.java)
        } catch (_: Exception) {
            raspberryPiApi = null
        }
    }

    fun updateRaspberryPiHost(host: String) {
        var clean = host.trim()
        if (clean.isBlank()) return

        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            clean = "http://$clean"
        }

        val isTunnel = clean.contains("ngrok", ignoreCase = true) || clean.contains("loca.lt", ignoreCase = true)
        val authority = clean.substringAfter("://").substringBefore("/")
        if (!authority.contains(":") && !isTunnel) {
            // Append default port 5000 if not specified on local IP
            clean = clean.replace(authority, "$authority:5000")
        }

        if (!clean.endsWith("/")) {
            clean = "$clean/"
        }

        _raspberryPiHost.value = clean
        _connectionMode.value = ConnectionMode.RASPBERRY_PI
        initRetrofit()
        coroutineScope.launch(Dispatchers.IO) {
            pollRaspberryPi()
        }
    }

    private var firestoreListener: ListenerRegistration? = null
    private var esp32FirestoreListener: ListenerRegistration? = null
    private var rtdbListener: ValueEventListener? = null
    private var rtdbRef: com.google.firebase.database.DatabaseReference? = null

    private fun DataSnapshot.asDouble(): Double? {
        val raw = value ?: return null
        return when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull()
            else -> null
        }
    }

    private fun DataSnapshot.asBoolean(): Boolean? {
        val raw = value ?: return null
        return when (raw) {
            is Boolean -> raw
            is Number -> raw.toInt() != 0
            is String -> raw.equals("true", ignoreCase = true) || raw == "1"
            else -> null
        }
    }

    private fun DataSnapshot.asLong(): Long? {
        val raw = value ?: return null
        return when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull()
            else -> null
        }
    }

    private fun DataSnapshot.firstDouble(vararg keys: String): Double? {
        for (k in keys) {
            val v = child(k).asDouble()
            if (v != null) return v
        }
        return null
    }

    private fun DataSnapshot.firstBoolean(vararg keys: String): Boolean? {
        for (k in keys) {
            val v = child(k).asBoolean()
            if (v != null) return v
        }
        return null
    }

    private fun JSONObject.optDoubleAny(vararg keys: String): Double? {
        for (k in keys) {
            if (!has(k) || isNull(k)) continue
            val raw = opt(k) ?: continue
            when (raw) {
                is Number -> return raw.toDouble()
                is String -> raw.trim().toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun JSONObject.optBooleanAny(vararg keys: String): Boolean? {
        for (k in keys) {
            if (!has(k) || isNull(k)) continue
            val raw = opt(k) ?: continue
            when (raw) {
                is Boolean -> return raw
                is Number -> return raw.toInt() != 0
                is String -> return raw.equals("true", ignoreCase = true) || raw == "1"
            }
        }
        return null
    }

    private val numberRegex = Regex("-?\\d+(\\.\\d+)?")

    private fun parseFlexibleDouble(raw: Any?): Double? {
        if (raw == null || raw === JSONObject.NULL) return null
        return when (raw) {
            is Number -> raw.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }
            is String -> {
                val trimmed = raw.trim()
                trimmed.toDoubleOrNull()
                    ?: numberRegex.find(trimmed)?.value?.toDoubleOrNull()
            }
            else -> null
        }
    }

    private data class DiscoveredGasReading(
        val path: String,
        val key: String,
        val value: Double,
        val priority: Int
    )

    private fun isIgnoredKeyForEsp32(keyLower: String): Boolean {
        val exactIgnored = setOf(
            "updated_at", "timestamp", "time", "ts", "millis", "uptime", "rssi",
            "wifi", "ip", "mac", "fan", "fan1", "fan2", "fan1_state", "fan2_state",
            "fan_status", "cooling", "cooling_active", "relay", "servo", "door",
            "battery", "battery_percent", "solar", "solar_watts", "solar_power",
            "lat", "lng", "latitude", "longitude", "id", "code", "threshold", "limit",
            "alert", "status"
        )
        if (keyLower in exactIgnored) return true
        return keyLower.contains("temp") ||
            keyLower.contains("hum") ||
            keyLower.contains("time") ||
            keyLower.contains("stamp") ||
            keyLower.contains("updated") ||
            keyLower.contains("fan") ||
            keyLower.contains("cool") ||
            keyLower.contains("batt") ||
            keyLower.contains("solar") ||
            keyLower.contains("rssi")
    }

    private fun esp32KeyPriority(pathLower: String, keyLower: String): Int {
        val isExplicitEspBranch = pathLower.contains("esp") ||
            pathLower.contains("creat") ||
            pathLower.contains("mq") ||
            pathLower.contains("gas") ||
            pathLower.contains("sensor")
        val isGasKey = keyLower.startsWith("mq") ||
            keyLower.contains("gas") ||
            keyLower.contains("ppm") ||
            keyLower.contains("smoke") ||
            keyLower.contains("nh3") ||
            keyLower.contains("ammonia") ||
            keyLower.contains("eth") ||
            keyLower.contains("co2") ||
            keyLower.contains("voc") ||
            keyLower.contains("aqi") ||
            keyLower.contains("air") ||
            keyLower.startsWith("sensor") ||
            keyLower.startsWith("adc") ||
            keyLower.startsWith("raw") ||
            keyLower.startsWith("val") ||
            keyLower.startsWith("reading") ||
            keyLower.startsWith("level") ||
            keyLower in setOf("s1", "s2", "g1", "g2", "a0", "a1")

        return when {
            keyLower in setOf("mq1_gas", "mq2_gas", "mq1", "mq2", "mq135", "mq137", "gas1", "gas2") -> 100
            isExplicitEspBranch && isGasKey -> 90
            isGasKey -> 80
            isExplicitEspBranch -> 60
            else -> 20
        }
    }

    private fun collectEsp32Readings(
        obj: JSONObject,
        prefix: String,
        depth: Int,
        out: MutableList<DiscoveredGasReading>
    ) {
        if (depth > 5) return
        val piExcludedTopNodes = setOf("raspberry_pi", "pi", "pi_data", "remote_commands", "commands", "live_telemetry")

        val keys = mutableListOf<String>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            keys.add(iter.next())
        }
        if (keys.isEmpty()) return

        // If this object looks like Firebase .push() history entries (keys starting with '-'), inspect only latest entry
        val pushKeys = keys.filter { it.startsWith("-") && obj.optJSONObject(it) != null }.sorted()
        if (pushKeys.isNotEmpty() && pushKeys.size == keys.size) {
            val latestKey = pushKeys.last()
            val latestObj = obj.optJSONObject(latestKey)
            if (latestObj != null) {
                collectEsp32Readings(latestObj, "$prefix/$latestKey", depth + 1, out)
            }
            return
        }

        for (key in keys.sorted()) {
            val keyLower = key.lowercase().trim()
            if (depth == 0 && keyLower in piExcludedTopNodes) continue

            val childPath = if (prefix.isEmpty()) "/$key" else "$prefix/$key"
            val raw = obj.opt(key) ?: continue
            if (raw === JSONObject.NULL) continue

            when (raw) {
                is JSONObject -> {
                    collectEsp32Readings(raw, childPath, depth + 1, out)
                }
                is org.json.JSONArray -> {
                    for (i in 0 until min(raw.length(), 4)) {
                        val v = parseFlexibleDouble(raw.opt(i))
                        if (v != null && v >= 0.0 && v < 100_000.0 && !isIgnoredKeyForEsp32(keyLower)) {
                            out.add(
                                DiscoveredGasReading(
                                    path = "$childPath[$i]",
                                    key = "${key}_${i + 1}",
                                    value = v,
                                    priority = esp32KeyPriority(childPath.lowercase(), keyLower)
                                )
                            )
                        }
                    }
                }
                else -> {
                    if (isIgnoredKeyForEsp32(keyLower)) continue
                    val v = parseFlexibleDouble(raw)
                    if (v != null && v >= 0.0 && v < 100_000.0) {
                        out.add(
                            DiscoveredGasReading(
                                path = childPath,
                                key = key,
                                value = v,
                                priority = esp32KeyPriority(childPath.lowercase(), keyLower)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun extractEsp32FromJson(root: JSONObject, sourceLabel: String) {
        val topKeys = mutableListOf<String>()
        val it = root.keys()
        while (it.hasNext()) topKeys.add(it.next())

        val discovered = mutableListOf<DiscoveredGasReading>()
        collectEsp32Readings(root, "", 0, discovered)

        if (discovered.isEmpty()) {
            val topSummary = if (topKeys.isEmpty()) "empty DB" else topKeys.joinToString(", ")
            _esp32DetectedPaths.value = "RTDB Nodes: $topSummary (No ESP32 gas key found yet)"
            if (!_esp32Connected.value) {
                _esp32StatusText.value = "Waiting for ESP32 • Nodes: $topSummary"
            }
            return
        }

        // Order by highest priority first, then keep deterministic sensor 1 / sensor 2 order
        val maxPriority = discovered.maxOf { it.priority }
        val topTier = discovered
            .filter { it.priority >= max(60, maxPriority - 20) }
            .ifEmpty { discovered }
            .sortedWith(
                compareByDescending<DiscoveredGasReading> { it.priority }
                    .thenBy {
                        val kl = it.key.lowercase()
                        when {
                            kl.contains("1") || kl.contains("135") || kl.contains("137") || kl == "gas" -> 0
                            kl.contains("2") || kl.contains("smoke") -> 1
                            else -> 2
                        }
                    }
                    .thenBy { it.path.lowercase() }
            )

        val first = topTier.firstOrNull()
        val second = topTier.drop(1).firstOrNull { it.path != first?.path }

        if (first != null) {
            _esp32GasLevel1.value = first.value
            _esp32Sensor1Label.value = first.key
        }
        if (second != null) {
            _esp32GasLevel2.value = second.value
            _esp32Sensor2Label.value = second.key
        }

        _esp32Connected.value = true
        _esp32LastUpdated.value = System.currentTimeMillis()
        _esp32StatusText.value = "Live via $sourceLabel"
        _esp32DetectedPaths.value = buildString {
            append("Detected: ")
            if (first != null) append("${first.path}=${first.value.toInt()}")
            if (second != null) append(" • ${second.path}=${second.value.toInt()}")
        }
    }

    private fun snapshotToJson(snapshot: DataSnapshot): JSONObject? {
        if (!snapshot.exists()) return null
        val obj = JSONObject()
        for (child in snapshot.children) {
            val k = child.key ?: continue
            if (child.hasChildren()) {
                val sub = snapshotToJson(child)
                if (sub != null) obj.put(k, sub)
            } else {
                val v = child.value
                if (v != null) obj.put(k, v)
            }
        }
        return obj
    }

    /**
     * Direct HTTPS REST fetch from Firebase Realtime Database (.json).
     * Works reliably even on devices/emulators where SDK WebSocket or App Check stalls.
     */
    suspend fun pollFirebaseRtdbRest() {
        val baseUrl = _firebaseRtdbUrl.value.trimEnd('/')
        if (!baseUrl.startsWith("https://")) return
        try {
            val req = Request.Builder()
                .url("$baseUrl/.json")
                .get()
                .build()

            rtdbHttpClient.newCall(req).execute().use { response ->
                val code = response.code
                val bodyStr = response.body?.string()?.trim().orEmpty()

                if (code == 401 || code == 403) {
                    _syncStatus.value = "RTDB Rules Blocked ($code)"
                    _esp32StatusText.value = "Set Firebase RTDB Rules to read/write true"
                    _esp32DetectedPaths.value = "HTTP $code: Realtime DB rules blocked read"
                    return
                }
                if (!response.isSuccessful) {
                    if (!_deviceConnected.value) _syncStatus.value = "Cloud HTTP $code"
                    if (!_esp32Connected.value) _esp32StatusText.value = "Cloud HTTP $code"
                    return
                }
                if (bodyStr.isEmpty() || bodyStr == "null" || !bodyStr.startsWith("{")) {
                    if (!_deviceConnected.value) _syncStatus.value = "Connected • Waiting for Pi"
                    if (!_esp32Connected.value) {
                        _esp32StatusText.value = "Firebase DB is empty (no data pushed yet)"
                        _esp32DetectedPaths.value = "Connected to RTDB • Database is empty"
                    }
                    return
                }

                val root = JSONObject(bodyStr)

                // A) Smart auto-discovery for ESP32 Dual MQ Sensors across ANY node/key in RTDB
                extractEsp32FromJson(root, "Firebase RTDB")

                // B) Parse Raspberry Pi 5 Telemetry (/raspberry_pi primary + flexible fallbacks)
                if (_connectionMode.value == ConnectionMode.CLOUD_SYNC) {
                    val piCandidates = listOfNotNull(
                        root.optJSONObject("raspberry_pi"),
                        root.optJSONObject("pi"),
                        root.optJSONObject("pi_data"),
                        root.optJSONObject("live_telemetry"),
                        root.optJSONObject("cold_storage"),
                        root
                    )
                    var parsedPi = false
                    for (node in piCandidates) {
                        val nestedC1 = node.optJSONObject("chamber1") ?: node.optJSONObject("ch1")
                        val nestedC2 = node.optJSONObject("chamber2") ?: node.optJSONObject("ch2")
                        val nestedOut = node.optJSONObject("outside") ?: node.optJSONObject("ambient")

                        val c1Temp = node.optDoubleAny("ch1_temp", "temp_c1", "temp1", "c1_temp", "temperature1", "temperature", "temp")
                            ?: nestedC1?.optDoubleAny("temperature", "temp")
                        val c2Temp = node.optDoubleAny("ch2_temp", "temp_c2", "temp2", "c2_temp", "temperature2")
                            ?: nestedC2?.optDoubleAny("temperature", "temp")
                        val c1Hum = node.optDoubleAny("ch1_humidity", "hum1", "c1_humidity", "humidity1", "humidity")
                            ?: nestedC1?.optDoubleAny("humidity", "hum")
                        val c2Hum = node.optDoubleAny("ch2_humidity", "hum2", "c2_humidity", "humidity2")
                            ?: nestedC2?.optDoubleAny("humidity", "hum")
                        val ambTemp = node.optDoubleAny("ambient_temp", "outside_temp", "temp_c3", "out_temp")
                            ?: nestedOut?.optDoubleAny("temperature", "temp")
                        val ambHum = node.optDoubleAny("ambient_humidity", "outside_humidity", "out_humidity")
                            ?: nestedOut?.optDoubleAny("humidity", "hum")

                        if (c1Temp != null || c2Temp != null || ambTemp != null || c1Hum != null) {
                            val c1Gas = node.optDoubleAny("ch1_gas_ppm", "ammonia_ppm", "mq137_ppm", "gas1_ppm") ?: 0.0
                            val c2Gas = node.optDoubleAny("ch2_gas_ppm", "smoke_level", "mq2_ppm", "gas2_ppm") ?: 0.0
                            val fan1 = node.optBooleanAny("fan1_state", "fan_status", "fans") ?: _fansActive.value
                            val fan2 = node.optBooleanAny("fan2_state") ?: false
                            val cooling = node.optBooleanAny("cooling_active", "cooling") ?: _coolingActive.value
                            val solarW = node.optDoubleAny("solar_watts", "solar_power")
                            val battPct = node.optDoubleAny("battery_percent", "battery")?.toInt()

                            applyPiTelemetry(
                                c1Temp = c1Temp ?: _chamber1.value.currentTemp,
                                c1Hum = c1Hum ?: _chamber1.value.humidity,
                                c1Gas = c1Gas,
                                c2Temp = c2Temp ?: _chamber2.value.currentTemp,
                                c2Hum = c2Hum ?: _chamber2.value.humidity,
                                c2Gas = c2Gas,
                                ambTemp = ambTemp ?: _outsideTemp.value,
                                ambHum = ambHum ?: _outsideHumidity.value,
                                fan1 = fan1,
                                fan2 = fan2,
                                cooling = cooling,
                                updatedAt = System.currentTimeMillis(),
                                solarWatts = solarW,
                                batteryPercent = battPct
                            )
                            parsedPi = true
                            break
                        }
                    }
                    if (!parsedPi && !_deviceConnected.value) {
                        _syncStatus.value = "Cloud Connected • Waiting for Pi"
                    }
                }
            }
        } catch (e: Exception) {
            if (!_deviceConnected.value) {
                _syncStatus.value = "Reconnecting to Firebase..."
            }
        }
    }

    private fun patchFirebaseRtdbRest(path: String, payload: Map<String, Any>) {
        val baseUrl = _firebaseRtdbUrl.value.trimEnd('/')
        if (!baseUrl.startsWith("https://")) return
        try {
            val json = JSONObject(payload).toString()
            val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/$path.json")
                .patch(body)
                .build()
            rtdbHttpClient.newCall(req).execute().close()
        } catch (_: Exception) {}
    }

    private fun applyPiTelemetry(
        c1Temp: Double,
        c1Hum: Double,
        c1Gas: Double,
        c2Temp: Double,
        c2Hum: Double,
        c2Gas: Double,
        ambTemp: Double,
        ambHum: Double,
        fan1: Boolean,
        fan2: Boolean,
        cooling: Boolean,
        updatedAt: Long,
        solarWatts: Double? = null,
        batteryPercent: Int? = null
    ) {
        val now = System.currentTimeMillis()
        _deviceConnected.value = true
        _syncStatus.value = "Pi Live (Firebase)"
        _lastUpdatedTime.value = now

        _chamber1.value = _chamber1.value.copy(
            currentTemp = c1Temp,
            humidity = c1Hum,
            status = if (c1Temp == 0.0 && c1Hum == 0.0) "Unavailable" else if (abs(c1Temp - 12.0) <= 3.0) "Normal" else "Warning",
            coolingActive = cooling,
            fanActive = fan1
        )

        _chamber2.value = _chamber2.value.copy(
            currentTemp = c2Temp,
            humidity = c2Hum,
            status = if (c2Temp == 0.0 && c2Hum == 0.0) "Unavailable" else if (abs(c2Temp - 4.0) <= 3.0) "Normal" else "Warning",
            coolingActive = cooling,
            fanActive = fan2
        )

        _outsideTemp.value = ambTemp
        _outsideHumidity.value = ambHum
        _ch1GasPpm.value = c1Gas
        _ch2GasPpm.value = c2Gas
        val highGas = c1Gas > 50.0 || c2Gas > 50.0
        _gasStatus.value = if (highGas) "Elevated" else "Normal"
        _airQuality.value = if (highGas) "Warning" else "Good"
        _coolingActive.value = cooling
        _fansActive.value = fan1 || fan2

        if (solarWatts != null || batteryPercent != null) {
            _powerData.value = _powerData.value.copy(
                solarInputWatts = solarWatts ?: _powerData.value.solarInputWatts,
                batteryPercent = batteryPercent ?: _powerData.value.batteryPercent,
                isCharging = (solarWatts ?: _powerData.value.solarInputWatts) > 50.0
            )
        }

        if (now - lastSnapshotRecordedMs >= 15_000L) {
            lastSnapshotRecordedMs = now
            coroutineScope.launch(Dispatchers.IO) {
                recordSensorSnapshot()
            }
        }
    }

    private fun startFirestoreSync() {
        if (firestoreListener != null || rtdbListener != null) return
        _syncStatus.value = "Connecting to Cloud..."

        // 1. Firebase Realtime Database Listener (Primary path for ESP32 /esp32 and Pi /raspberry_pi)
        try {
            val ref = FirebaseDatabase.getInstance(_firebaseRtdbUrl.value).reference
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!snapshot.exists()) return
                    try {
                        // A) Smart auto-discovery for ESP32 Dual MQ Sensors via SDK push
                        snapshotToJson(snapshot)?.let { jsonTree ->
                            extractEsp32FromJson(jsonTree, "Firebase RTDB Live")
                        }

                        // B) Parse Raspberry Pi 5 Telemetry (/raspberry_pi primary, plus fallbacks)
                        if (_connectionMode.value == ConnectionMode.CLOUD_SYNC) {
                            val piNodes = listOf(
                                snapshot.child("raspberry_pi"),
                                snapshot.child("pi"),
                                snapshot.child("cold_storage"),
                                snapshot
                            )
                            for (node in piNodes) {
                                if (!node.exists()) continue
                                val c1Temp = node.firstDouble("ch1_temp", "temp_c1", "temp1")
                                val c2Temp = node.firstDouble("ch2_temp", "temp_c2", "temp2")
                                if (c1Temp != null || c2Temp != null) {
                                    applyPiTelemetry(
                                        c1Temp = c1Temp ?: 0.0,
                                        c1Hum = node.firstDouble("ch1_humidity", "hum1", "humidity") ?: 0.0,
                                        c1Gas = node.firstDouble("ch1_gas_ppm", "ammonia_ppm") ?: 0.0,
                                        c2Temp = c2Temp ?: 0.0,
                                        c2Hum = node.firstDouble("ch2_humidity", "hum2") ?: 0.0,
                                        c2Gas = node.firstDouble("ch2_gas_ppm", "smoke_level") ?: 0.0,
                                        ambTemp = node.firstDouble("ambient_temp", "outside_temp", "temp_c3") ?: 0.0,
                                        ambHum = node.firstDouble("ambient_humidity", "outside_humidity") ?: 0.0,
                                        fan1 = node.firstBoolean("fan1_state", "fan_status") ?: true,
                                        fan2 = node.firstBoolean("fan2_state") ?: false,
                                        cooling = node.firstBoolean("cooling_active") ?: true,
                                        updatedAt = node.child("updated_at").asLong() ?: System.currentTimeMillis()
                                    )
                                    break
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                override fun onCancelled(error: DatabaseError) {
                    _esp32StatusText.value = "RTDB Error: ${error.message}"
                }
            }
            rtdbRef = ref
            rtdbListener = listener
            ref.addValueEventListener(listener)
        } catch (e: Exception) {
            _esp32StatusText.value = "RTDB Init Error: ${e.localizedMessage ?: "Check URL"}"
        }

        // 2. Named Firebase Firestore Listener (Enterprise DB provisioned by AI Studio)
        try {
            val db = FirebaseFirestore.getInstance(firestoreDatabaseId)

            esp32FirestoreListener = db.collection("cold_storage")
                .document("esp32_gas")
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        val g1 = (snap.get("mq1_gas") as? Number)?.toDouble()
                            ?: (snap.get("gas1") as? Number)?.toDouble()
                            ?: (snap.get("gas_level") as? Number)?.toDouble()
                        val g2 = (snap.get("mq2_gas") as? Number)?.toDouble()
                            ?: (snap.get("gas2") as? Number)?.toDouble()
                        if (g1 != null || g2 != null) {
                            if (g1 != null) _esp32GasLevel1.value = g1
                            if (g2 != null) _esp32GasLevel2.value = g2
                            _esp32Connected.value = true
                            _esp32LastUpdated.value = System.currentTimeMillis()
                            _esp32StatusText.value = "Live via Firebase Firestore"
                        }
                    }
                }

            firestoreListener = db.collection("cold_storage")
                .document("live_telemetry")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        if (_connectionMode.value == ConnectionMode.CLOUD_SYNC && !_deviceConnected.value) {
                            _syncStatus.value = "Cloud Sync Waiting"
                        }
                        return@addSnapshotListener
                    }

                    if (snapshot != null && snapshot.exists() && _connectionMode.value == ConnectionMode.CLOUD_SYNC) {
                        try {
                            val c1Temp = (snapshot.get("ch1_temp") as? Number)?.toDouble() ?: 0.0
                            val c1Hum = (snapshot.get("ch1_humidity") as? Number)?.toDouble() ?: 0.0
                            val c1Gas = (snapshot.get("ch1_gas_ppm") as? Number)?.toDouble() ?: 0.0
                            val c2Temp = (snapshot.get("ch2_temp") as? Number)?.toDouble() ?: 0.0
                            val c2Hum = (snapshot.get("ch2_humidity") as? Number)?.toDouble() ?: 0.0
                            val c2Gas = (snapshot.get("ch2_gas_ppm") as? Number)?.toDouble() ?: 0.0
                            val ambTemp = (snapshot.get("ambient_temp") as? Number)?.toDouble() ?: 0.0
                            val ambHum = (snapshot.get("ambient_humidity") as? Number)?.toDouble() ?: 0.0
                            val fan1 = snapshot.getBoolean("fan1_state") ?: true
                            val fan2 = snapshot.getBoolean("fan2_state") ?: false
                            val cooling = snapshot.getBoolean("cooling_active") ?: true
                            val updatedAt = (snapshot.get("updated_at") as? Number)?.toLong() ?: System.currentTimeMillis()

                            applyPiTelemetry(
                                c1Temp = c1Temp,
                                c1Hum = c1Hum,
                                c1Gas = c1Gas,
                                c2Temp = c2Temp,
                                c2Hum = c2Hum,
                                c2Gas = c2Gas,
                                ambTemp = ambTemp,
                                ambHum = ambHum,
                                fan1 = fan1,
                                fan2 = fan2,
                                cooling = cooling,
                                updatedAt = updatedAt
                            )
                        } catch (_: Exception) {}
                    }
                }
        } catch (_: Exception) {
            if (!_deviceConnected.value) {
                _syncStatus.value = "Cloud Ready (RTDB)"
            }
        }
    }

    private fun stopFirestoreSync() {
        firestoreListener?.remove()
        firestoreListener = null
        esp32FirestoreListener?.remove()
        esp32FirestoreListener = null
        rtdbListener?.let { listener ->
            rtdbRef?.removeEventListener(listener)
        }
        rtdbListener = null
        rtdbRef = null
    }

    fun setConnectionMode(mode: ConnectionMode) {
        _connectionMode.value = mode
        when (mode) {
            ConnectionMode.CLOUD_SYNC -> {
                startFirestoreSync()
                _syncStatus.value = "Cloud Live"
            }
            ConnectionMode.RASPBERRY_PI -> {
                stopFirestoreSync()
                _deviceConnected.value = false
                _syncStatus.value = "Local Wi-Fi"
                _chamber1.value = _chamber1.value.copy(currentTemp = 0.0, humidity = 0.0, status = "Disconnected", coolingActive = false, fanActive = false)
                _chamber2.value = _chamber2.value.copy(currentTemp = 0.0, humidity = 0.0, status = "Disconnected", coolingActive = false, fanActive = false)
                _outsideTemp.value = 0.0
                _outsideHumidity.value = 0.0
                _gasStatus.value = "Unknown"
                _coolingActive.value = false
                _fansActive.value = false
                coroutineScope.launch(Dispatchers.IO) {
                    pollRaspberryPi()
                }
            }
            ConnectionMode.DEMO -> {
                stopFirestoreSync()
                _deviceConnected.value = true
                _syncStatus.value = "Demo Mode"
            }
        }
    }

    fun setOnline(online: Boolean) {
        _isOnline.value = online
        _syncStatus.value = if (online) "Synced" else "Offline"
    }

    suspend fun triggerManualSync() {
        if (!_isOnline.value) return
        _syncStatus.value = "Syncing..."
        if (_connectionMode.value == ConnectionMode.CLOUD_SYNC) {
            pollFirebaseRtdbRest()
        } else if (_connectionMode.value == ConnectionMode.RASPBERRY_PI) {
            pollRaspberryPi()
        } else {
            delay(500)
            _syncStatus.value = "Synced"
        }
    }

    fun toggleCooling(enabled: Boolean) {
        _coolingActive.value = enabled
        _chamber1.value = _chamber1.value.copy(coolingActive = enabled)
        _chamber2.value = _chamber2.value.copy(coolingActive = enabled)

        if (_connectionMode.value == ConnectionMode.RASPBERRY_PI) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val response = raspberryPiApi?.toggleCooling(enabled)
                    if (response != null && response.isSuccessful) {
                        _coolingActive.value = enabled
                    }
                } catch (_: Exception) {}
            }
        } else if (_connectionMode.value == ConnectionMode.CLOUD_SYNC) {
            coroutineScope.launch(Dispatchers.IO) {
                val cmd = mapOf<String, Any>("cooling_active" to enabled, "updated_at" to System.currentTimeMillis())
                patchFirebaseRtdbRest("remote_commands", cmd)
                try {
                    FirebaseDatabase.getInstance(_firebaseRtdbUrl.value).reference
                        .child("remote_commands")
                        .updateChildren(cmd)
                } catch (_: Exception) {}
                try {
                    FirebaseFirestore.getInstance(firestoreDatabaseId).collection("cold_storage")
                        .document("remote_commands")
                        .set(cmd, SetOptions.merge())
                } catch (_: Exception) {}
            }
        }
    }

    fun toggleFans(enabled: Boolean) {
        _fansActive.value = enabled
        _chamber1.value = _chamber1.value.copy(fanActive = enabled)
        _chamber2.value = _chamber2.value.copy(fanActive = enabled)

        if (_connectionMode.value == ConnectionMode.RASPBERRY_PI) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val response = raspberryPiApi?.toggleFans(enabled)
                    if (response != null && response.isSuccessful) {
                        _fansActive.value = enabled
                    }
                } catch (_: Exception) {}
            }
        } else if (_connectionMode.value == ConnectionMode.CLOUD_SYNC) {
            coroutineScope.launch(Dispatchers.IO) {
                val cmd = mapOf<String, Any>("fan1_state" to enabled, "fan2_state" to enabled, "updated_at" to System.currentTimeMillis())
                patchFirebaseRtdbRest("remote_commands", cmd)
                try {
                    FirebaseDatabase.getInstance(_firebaseRtdbUrl.value).reference
                        .child("remote_commands")
                        .updateChildren(cmd)
                } catch (_: Exception) {}
                try {
                    FirebaseFirestore.getInstance(firestoreDatabaseId).collection("cold_storage")
                        .document("remote_commands")
                        .set(cmd, SetOptions.merge())
                } catch (_: Exception) {}
            }
        }
    }


    /**
     * Continuous background loop that updates live telemetry every 2.5 seconds.
     */
    private suspend fun startTelemetryLoop() {
        while (coroutineScope.isActive) {
            try {
                when (_connectionMode.value) {
                    ConnectionMode.DEMO -> {
                        _deviceConnected.value = true
                        simulateTelemetryTick()
                        pollFirebaseRtdbRest()
                    }
                    ConnectionMode.RASPBERRY_PI -> {
                        pollRaspberryPi()
                        pollFirebaseRtdbRest()
                    }
                    ConnectionMode.CLOUD_SYNC -> {
                        if (firestoreListener == null && rtdbListener == null) {
                            startFirestoreSync()
                        }
                        pollFirebaseRtdbRest()
                    }
                }
            } catch (_: Exception) {
                if (_connectionMode.value != ConnectionMode.CLOUD_SYNC) {
                    _deviceConnected.value = false
                }
            }
            delay(2500)
        }
    }

    private suspend fun pollRaspberryPi() {
        val api = raspberryPiApi
        if (api == null) {
            _deviceConnected.value = false
            _chamber1.value = _chamber1.value.copy(status = "Disconnected", currentTemp = 0.0, humidity = 0.0)
            _chamber2.value = _chamber2.value.copy(status = "Disconnected", currentTemp = 0.0, humidity = 0.0)
            return
        }

        try {
            // Verify health endpoint and fetch live telemetry
            val response = api.getLiveTelemetry()

            if (response.isSuccessful && response.body() != null) {
                val data = response.body()!!
                _deviceConnected.value = true
                _lastUpdatedTime.value = System.currentTimeMillis()

                _chamber1.value = _chamber1.value.copy(
                    currentTemp = data.chamber1.temperature,
                    humidity = data.chamber1.humidity,
                    status = if (data.chamber1.temperature == 0.0) "Unavailable" else if (abs(data.chamber1.temperature - 12.0) <= 2.0) "Normal" else "Warning",
                    coolingActive = data.cooling,
                    fanActive = data.fans,
                    doorOpen = data.doorOpen
                )

                _chamber2.value = _chamber2.value.copy(
                    currentTemp = data.chamber2.temperature,
                    humidity = data.chamber2.humidity,
                    status = if (data.chamber2.temperature == 0.0) "Unavailable" else if (abs(data.chamber2.temperature - 4.0) <= 2.0) "Normal" else "Warning",
                    coolingActive = data.cooling,
                    fanActive = data.fans,
                    doorOpen = data.doorOpen
                )

                _outsideTemp.value = data.outside.temperature
                _outsideHumidity.value = data.outside.humidity
                _gasStatus.value = if (data.gasStatus.equals("normal", true)) "Normal" else "Elevated"
                _coolingActive.value = data.cooling
                _fansActive.value = data.fans

                _powerData.value = _powerData.value.copy(
                    solarInputWatts = data.solarPower,
                    batteryPercent = data.battery,
                    isCharging = data.solarPower > 100
                )

                recordSensorSnapshot()
            } else {
                _deviceConnected.value = false
                _chamber1.value = _chamber1.value.copy(status = "Disconnected", currentTemp = 0.0, humidity = 0.0)
                _chamber2.value = _chamber2.value.copy(status = "Disconnected", currentTemp = 0.0, humidity = 0.0)
            }
        } catch (_: Exception) {
            _deviceConnected.value = false
            _chamber1.value = _chamber1.value.copy(status = "Disconnected", currentTemp = 0.0, humidity = 0.0)
            _chamber2.value = _chamber2.value.copy(status = "Disconnected", currentTemp = 0.0, humidity = 0.0)
        }
    }

    private suspend fun simulateTelemetryTick() {
        simulationStep++
        val now = System.currentTimeMillis()
        _lastUpdatedTime.value = now

        // Micro-fluctuations around target temps (Chamber 1 = 12°C, Chamber 2 = 4°C, Outside = 28°C)
        val c1Noise = sin(simulationStep * 0.15) * 0.4 + (Random.nextDouble(-0.15, 0.15))
        val c2Noise = cos(simulationStep * 0.12) * 0.3 + (Random.nextDouble(-0.1, 0.1))
        val outNoise = sin(simulationStep * 0.08) * 0.8 + (Random.nextDouble(-0.2, 0.2))

        val c1Temp = (12.0 + c1Noise).coerceIn(10.5, 14.5)
        val c2Temp = (4.0 + c2Noise).coerceIn(2.5, 6.0)
        val outTemp = (28.0 + outNoise).coerceIn(25.0, 32.0)

        val hum1 = (62.0 + sin(simulationStep * 0.2) * 2.0).coerceIn(58.0, 70.0)
        val hum2 = (60.0 + cos(simulationStep * 0.2) * 1.5).coerceIn(55.0, 68.0)
        val outHum = (62.0 + sin(simulationStep * 0.1) * 3.0).coerceIn(50.0, 75.0)

        // Solar & Battery simulation: Solar fluctuates slightly around 620W, Battery around 78%
        val solarW = (620.0 + sin(simulationStep * 0.1) * 25.0).coerceIn(580.0, 660.0)
        val battPct = 78
        val battVolt = 12.4 + (sin(simulationStep * 0.05) * 0.1)

        _chamber1.value = _chamber1.value.copy(
            currentTemp = (c1Temp * 10).toInt() / 10.0,
            humidity = (hum1 * 10).toInt() / 10.0,
            status = if (c1Temp > 13.5) "Warning" else "Normal"
        )

        _chamber2.value = _chamber2.value.copy(
            currentTemp = (c2Temp * 10).toInt() / 10.0,
            humidity = (hum2 * 10).toInt() / 10.0,
            status = if (c2Temp > 5.5) "Warning" else "Normal"
        )

        _outsideTemp.value = (outTemp * 10).toInt() / 10.0
        _outsideHumidity.value = (outHum * 10).toInt() / 10.0

        _powerData.value = _powerData.value.copy(
            solarInputWatts = (solarW * 10).toInt() / 10.0,
            batteryPercent = battPct,
            batteryVoltage = (battVolt * 100).toInt() / 100.0,
            batteryCurrent = 8.2,
            isCharging = true
        )

        // Save a reading snapshot to DB every 5 steps
        if (simulationStep % 5 == 0) {
            recordSensorSnapshot()
        }

        // Automatic Market Price Surge Detection: Checks crops and generates price spike notification
        if (simulationStep % 8 == 0) {
            checkAndGeneratePriceHikeAlert()
        }
    }

    private suspend fun checkAndGeneratePriceHikeAlert() {
        try {
            val highDemandCrops = com.example.data.model.IndianAgriMarketCatalog.getPriceHikeItems()
            if (highDemandCrops.isNotEmpty()) {
                val sampleCrop = highDemandCrops[simulationStep % highDemandCrops.size]
                val alertId = "PRICE-${sampleCrop.id}-${System.currentTimeMillis() / 60000}"
                val existing = alertDao.getAlertById(alertId)
                if (existing == null) {
                    val alert = AlertItem(
                        id = alertId,
                        severity = AlertSeverity.INFO,
                        title = "मंडी भाव में उछाल: ${sampleCrop.nameHindi} (+${sampleCrop.priceTrendPercent}%)",
                        message = "${sampleCrop.emoji} ${sampleCrop.nameHindi} (${sampleCrop.nameEnglish}) का भाव ₹${sampleCrop.previousPrice} से बढ़कर ₹${sampleCrop.currentPricePerKgOrUnit}/${sampleCrop.unit} हो गया है (${sampleCrop.majorState} मंडी)। कोल्ड स्टोरेज से बिक्री का उत्तम समय!",
                        target = "${sampleCrop.nameEnglish} • ₹${sampleCrop.currentPricePerKgOrUnit}/${sampleCrop.unit}",
                        timestamp = System.currentTimeMillis(),
                        isRead = false
                    )
                    alertDao.insertAlert(alert)
                }
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun recordSensorSnapshot() {
        val reading = SensorReading(
            timestamp = System.currentTimeMillis(),
            chamber1Temp = _chamber1.value.currentTemp,
            chamber1Humidity = _chamber1.value.humidity,
            chamber2Temp = _chamber2.value.currentTemp,
            chamber2Humidity = _chamber2.value.humidity,
            outsideTemp = _outsideTemp.value,
            outsideHumidity = _outsideHumidity.value,
            gasStatus = _gasStatus.value,
            airQuality = _airQuality.value,
            batteryPercent = _powerData.value.batteryPercent,
            batteryVoltage = _powerData.value.batteryVoltage,
            batteryCurrent = _powerData.value.batteryCurrent,
            batteryTemp = _powerData.value.batteryTemperature,
            solarInputWatts = _powerData.value.solarInputWatts,
            coolingSystemOn = _coolingActive.value,
            fansOn = _fansActive.value,
            door1Open = _chamber1.value.doorOpen,
            door2Open = _chamber2.value.doorOpen,
            isSynced = _isOnline.value
        )
        sensorReadingDao.insertReading(reading)
        sensorReadingDao.trimOldReadings()
    }

    /**
     * Seeds initial crates, alerts, and historical readings if table is empty.
     */
    private suspend fun seedInitialDatabaseIfEmpty() {
        if (crateDao.getActiveCrateCount() == 0) {
            val now = System.currentTimeMillis()
            val dayMs = 86_400_000L
            val hourMs = 3_600_000L

            val initialCrates = listOf(
                Crate(
                    id = "CR001",
                    product = "Mango",
                    chamber = "Chamber 1",
                    quantity = 250.0,
                    unit = "kg",
                    storageTimestamp = now - (2 * hourMs),
                    expectedShelfLifeDays = 21,
                    targetTemp = 12.0,
                    targetHumidity = 85.0,
                    freshnessPercent = 85,
                    status = "Healthy",
                    notes = "Alphonso harvest from Ratnagiri lot #4A"
                ),
                Crate(
                    id = "CR002",
                    product = "Tomato",
                    chamber = "Chamber 2",
                    quantity = 180.0,
                    unit = "kg",
                    storageTimestamp = now - (4 * hourMs),
                    expectedShelfLifeDays = 14,
                    targetTemp = 4.0,
                    targetHumidity = 72.0,
                    freshnessPercent = 72,
                    status = "Healthy",
                    notes = "Vine-ripened organic batch"
                ),
                Crate(
                    id = "CR003",
                    product = "Banana",
                    chamber = "Chamber 1",
                    quantity = 320.0,
                    unit = "kg",
                    storageTimestamp = now - (1 * dayMs + 5 * hourMs),
                    expectedShelfLifeDays = 10,
                    targetTemp = 12.0,
                    targetHumidity = 75.0,
                    freshnessPercent = 45,
                    status = "Watch",
                    notes = "Ethylene sensitive. Monitor ventilation."
                ),
                Crate(
                    id = "CR004",
                    product = "Flower",
                    chamber = "Chamber 2",
                    quantity = 50.0,
                    unit = "boxes",
                    storageTimestamp = now - (2 * dayMs + 3 * hourMs),
                    expectedShelfLifeDays = 7,
                    targetTemp = 4.0,
                    targetHumidity = 60.0,
                    freshnessPercent = 28,
                    status = "Spoiled Risk",
                    notes = "Cut carnations and roses; low humidity risk."
                )
            )
            crateDao.insertCrates(initialCrates)
        }

        // Seed Alerts
        val existingAlerts = alertDao.getAllAlerts().firstOrNull() ?: emptyList()
        if (existingAlerts.isEmpty()) {
            val now = System.currentTimeMillis()
            val hourMs = 3_600_000L

            val initialAlerts = listOf(
                AlertItem(
                    id = "ALT-001",
                    severity = AlertSeverity.CRITICAL,
                    title = "Temperature High",
                    message = "Chamber 1 exceeded upper safe band by +2.0°C",
                    target = "Chamber 1 – 14°C (Target 12°C)",
                    timestamp = now - (2 * hourMs),
                    isRead = false
                ),
                AlertItem(
                    id = "ALT-002",
                    severity = AlertSeverity.WARNING,
                    title = "Gas Level Rise",
                    message = "MQ-2 sensor detected elevated ethylene and VOC levels",
                    target = "Chamber 2 – 75%",
                    timestamp = now - (4 * hourMs),
                    isRead = false
                ),
                AlertItem(
                    id = "ALT-003",
                    severity = AlertSeverity.WARNING,
                    title = "Door Open",
                    message = "Chamber 1 magnetic sensor open for more than 4 minutes",
                    target = "Chamber 1",
                    timestamp = now - (5 * hourMs),
                    isRead = false
                ),
                AlertItem(
                    id = "ALT-004",
                    severity = AlertSeverity.CRITICAL,
                    title = "Battery Low",
                    message = "Storage backup battery dropped below 20% threshold",
                    target = "Battery Level Low (20%)",
                    timestamp = now - (6 * hourMs),
                    isRead = true
                ),
                AlertItem(
                    id = "ALT-005",
                    severity = AlertSeverity.WARNING,
                    title = "Product Freshness Low",
                    message = "Crate freshness dropped to critical 28%",
                    target = "CR004 – Flower",
                    timestamp = now - (8 * hourMs),
                    isRead = true
                ),
                AlertItem(
                    id = "ALT-PRICE-001",
                    severity = AlertSeverity.INFO,
                    title = "मंडी भाव में उछाल: आम (Alphonso Mango) +25%",
                    message = "🥭 आम का थोक भाव बढ़कर ₹95/kg हो गया है (रत्नागिरी/वाशी मंडी)। कमरा 1 में रखे आम को बेचने का यह सबसे सही समय है!",
                    target = "Chamber 1 • Mango • ₹95/kg",
                    timestamp = now - (30 * 60 * 1000L),
                    isRead = false
                ),
                AlertItem(
                    id = "ALT-PRICE-002",
                    severity = AlertSeverity.INFO,
                    title = "मंडी भाव में उछाल: टमाटर (Tomato) +18%",
                    message = "🍅 टमाटर की कीमतें ₹32 से बढ़कर ₹38/kg पहुंच गई हैं (नासिक मंडी)। मुनाफा बुक करने के लिए स्टॉक चेक करें।",
                    target = "Chamber 2 • Tomato • ₹38/kg",
                    timestamp = now - (10 * 60 * 1000L),
                    isRead = false
                )
            )
            alertDao.insertAlerts(initialAlerts)
        }

        // Seed historical readings (24 hours history at 2 hour intervals)
        if (sensorReadingDao.getReadingCount() < 12) {
            val now = System.currentTimeMillis()
            val hourMs = 3_600_000L
            val historical = mutableListOf<SensorReading>()

            for (i in 12 downTo 0) {
                val t = now - (i * 2 * hourMs)
                val c1 = 12.0 + sin(i * 0.5) * 0.4
                val c2 = 4.0 + cos(i * 0.5) * 0.3
                val out = 27.5 + sin(i * 0.3) * 1.5

                historical.add(
                    SensorReading(
                        timestamp = t,
                        chamber1Temp = (c1 * 10).toInt() / 10.0,
                        chamber1Humidity = 62.0 + sin(i * 0.4) * 2.0,
                        chamber2Temp = (c2 * 10).toInt() / 10.0,
                        chamber2Humidity = 60.0 + cos(i * 0.4) * 2.0,
                        outsideTemp = (out * 10).toInt() / 10.0,
                        outsideHumidity = 62.0 + cos(i * 0.3) * 3.0,
                        solarInputWatts = max(0.0, 620.0 * sin((12 - i) / 12.0 * Math.PI)),
                        batteryPercent = (75 + i % 5),
                        isSynced = true
                    )
                )
            }
            sensorReadingDao.insertReadings(historical)
        }
    }

    // Crate actions
    suspend fun addCrate(crate: Crate) {
        crateDao.insertCrate(crate)
    }

    suspend fun updateCrate(crate: Crate) {
        crateDao.updateCrate(crate)
    }

    suspend fun archiveCrate(crateId: String) {
        crateDao.archiveCrate(crateId)
    }

    suspend fun getCrateById(crateId: String): Crate? {
        return crateDao.getCrateById(crateId)
    }

    // Alert actions
    suspend fun markAlertAsRead(alertId: String) {
        alertDao.markAsRead(alertId)
    }

    suspend fun markAllAlertsAsRead() {
        alertDao.markAllAsRead()
    }

    suspend fun deleteAlert(alertId: String) {
        alertDao.deleteAlert(alertId)
    }

    /**
     * Calculates scientific shelf-life prediction based on produce biology,
     * storage duration, temperature delta (Q10 food degradation model), and humidity.
     * Integrates full Indian agricultural catalog with market pricing.
     */
    fun calculateShelfLifePrediction(
        product: String,
        harvestDate: String,
        chamber: String,
        currentTemp: Double,
        currentHumidity: Double
    ): ShelfLifePrediction {
        // Find matching crop profile from Indian Agri Catalog
        val matchedCrop = com.example.data.model.IndianAgriMarketCatalog.findByName(product)
            ?: com.example.data.model.IndianAgriMarketCatalog.allProduces.first()

        val baseDays = matchedCrop.baseShelfLifeDays
        val optimalTemp = matchedCrop.optimalTemp
        val optimalHumidity = matchedCrop.optimalHumidity
        val tempTolerance = matchedCrop.tempTolerance

        // Q10 acceleration calculation: For every 10°C above optimal, degradation rate multiplies by ~2.2x
        val tempDelta = max(0.0, currentTemp - optimalTemp)
        val q10Factor = 2.2.pow(tempDelta / 10.0)

        // Humidity deficit penalty
        val humidityDeficit = max(0.0, optimalHumidity - currentHumidity)
        val humidityPenaltyFactor = 1.0 + (humidityDeficit / 100.0) * 0.8

        val totalDegradationRate = q10Factor * humidityPenaltyFactor

        // Execute 15-Feature Edge Neural Network (auto-generated by train.py)
        val neuralInputs = floatArrayOf(
            currentTemp.toFloat(),
            (currentTemp - optimalTemp).toFloat(),
            0.02f,
            (currentHumidity / 100.0).toFloat(),
            28.5f,
            0.12f,
            totalDegradationRate.toFloat(),
            0.0f,
            0.42f,
            0.85f,
            4.0f,
            0.30f,
            0.88f,
            0.82f,
            0.05f
        )
        val edgeInference = com.example.data.ai.VisionXEdgeNeuralModel.runInference(neuralInputs, product)

        val estimatedDaysRemaining = max(1, min(edgeInference.predictedShelfLifeDays, (baseDays / totalDegradationRate).toInt()))
        val confidence = edgeInference.confidencePercent

        val recommendation = when {
            tempDelta > 2.0 -> "Temperature is ${String.format("%.1f", tempDelta)}°C above optimal ($optimalTemp°C). Cooling adjustment can recover up to ${(baseDays * 0.3).toInt()} days of shelf life."
            humidityDeficit > 15.0 -> "Relative humidity is below target ($optimalHumidity%). Humidification recommended to prevent premature transpirational wilting."
            else -> "Storage chamber conditions are optimal. Respiration rate is stabilized within target range."
        }

        return ShelfLifePrediction(
            product = matchedCrop.nameEnglish,
            estimatedDays = estimatedDaysRemaining,
            confidencePercent = confidence,
            currentTemp = currentTemp,
            currentHumidity = currentHumidity,
            harvestDate = harvestDate,
            optimalTempRange = "$optimalTemp°C ± $tempTolerance°C",
            optimalHumidityRange = "${(optimalHumidity - 5).toInt()}% – ${(optimalHumidity + 5).toInt()}%",
            accelerationFactor = (totalDegradationRate * 100).toInt() / 100.0,
            recommendation = recommendation,
            currentMarketPrice = matchedCrop.currentPricePerKgOrUnit,
            priceUnit = matchedCrop.unit,
            majorState = matchedCrop.majorState,
            priceTrendPercent = matchedCrop.priceTrendPercent,
            cropCategory = matchedCrop.category.labelHindi,
            produceEmoji = matchedCrop.emoji
        )
    }

    private data class Quad(val first: Int, val second: Double, val third: Double, val fourth: Double)
}
