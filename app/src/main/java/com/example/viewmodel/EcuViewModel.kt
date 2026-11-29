package com.example.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.DtcCode
import com.example.model.EcuFile
import com.example.model.EcuPlugin
import com.example.model.LogEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin

class EcuViewModel : ViewModel() {

    // Navigation State
    var currentTab by mutableStateOf("Dashboard")
    var isFullscreen by mutableStateOf(false)
    var isSidebarExpanded by mutableStateOf(true)

    // Connection Info
    var connectionStatus by mutableStateOf("DISCONNECTED") // DISCONNECTED, CONNECTING, CONNECTED
    var connectionMode by mutableStateOf("Simulation Mode") // USB Serial (CH340), FTDI USB (CP210x), WiFi Bridge (ESP), Simulation Mode
    var writeLockEnabled by mutableStateOf(true)
    var expertModeEnabled by mutableStateOf(false)

    // Database / Logs
    val actionLogs = mutableStateListOf<LogEntry>()
    val dtcCodes = mutableStateListOf<DtcCode>()
    val ecuFiles = mutableStateListOf<EcuFile>()
    val plugins = mutableStateListOf<EcuPlugin>()

    // Live Telemetry Values
    var rpm by mutableStateOf(0f)
    var tps by mutableStateOf(0f) // Throttle Position Sensor %
    var mapKpa by mutableStateOf(98f) // Manifold Absolute Pressure kPa
    var afr by mutableStateOf(14.7f) // Air Fuel Ratio
    var ect by mutableStateOf(82f) // Engine Coolant Temp °C
    var iat by mutableStateOf(32f) // Intake Air Temp °C
    var batteryVoltage by mutableStateOf(13.8f)
    var ignitionTiming by mutableStateOf(12.5f) // °BTDC
    var injectionTime by mutableStateOf(2.4f) // ms
    var dutyCycle by mutableStateOf(0f) // Injector Duty Cycle

    // Simulation Engine control
    private var telemetryJob: Job? = null
    var isSimulatingEngineRun by mutableStateOf(true)

    // Grid Dimensions
    val rpmAxis = floatArrayOf(1000f, 1500f, 2000f, 2500f, 3000f, 4000f, 5000f, 6000f, 7000f) // 9 cols
    val tpsAxis = floatArrayOf(0f, 15f, 30f, 45f, 60f, 75f, 90f, 100f) // 8 rows

    // MAP values
    var workingMap = Array(8) { FloatArray(9) }
    var originalMap = Array(8) { FloatArray(9) }
    var scaleFactor2D by mutableStateOf(10f) // Zoom step helper for grid view

    // Multi-Selection in map editor
    var selectedRow by mutableStateOf(-1) // -1 is none, or single coordinates
    var selectedCol by mutableStateOf(-1)
    var selectedRangeRows = mutableStateListOf<Int>()
    var selectedRangeCols = mutableStateListOf<Int>()

    // Local Undo/Redo System
    private val undoStack = mutableListOf<Array<FloatArray>>()
    private val redoStack = mutableListOf<Array<FloatArray>>()
    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)

    // Stepper Increments
    var adjustmentStep by mutableStateOf(1.0f) // 0.1, 0.5, 1.0, 5.0, 10.0

    // Checklist settings
    var checklistVerified by mutableStateOf(false)
    var forceWriteOverride by mutableStateOf(false)
    var batteryThresholdVolt by mutableStateOf(11.5f)
    var autoChecksumCorrection by mutableStateOf(true)
    var originalChecksum by mutableStateOf("9F8ETD6C")

    fun calculateCurrentChecksum(): String {
        var aggregateSum = 0
        for (r in 0..7) {
            for (c in 0..8) {
                aggregateSum += (workingMap[r][c] * 10f).toInt()
            }
        }
        val checkCalc = (0x100 - (aggregateSum and 0xFF)) and 0xFF
        return "0x" + checkCalc.toString(16).uppercase()
    }

    // Bilinear Interpolation Switch
    var isBilinearSmoothMode by mutableStateOf(false)

    init {
        resetToDefaultMaps()
        loadDefaultDtcCodes()
        loadDefaultFilesList()
        loadDefaultPlugins()
        addLog("ECU_TUNER", "ECU Tuner Pro initialized. Systems standby.", "INFO")
        
        // Start live simulator
        startTelemetrySimulation()
    }

    private fun resetToDefaultMaps() {
        // Base mapping matrix - roughly represents engine milliseconds mapping
        val defaultMatrix = arrayOf(
            floatArrayOf(1.8f, 1.9f, 2.1f, 2.2f, 2.2f, 2.3f, 2.4f, 2.5f, 2.5f), // TPS 0%
            floatArrayOf(2.2f, 2.4f, 2.7f, 2.9f, 3.1f, 3.2f, 3.4f, 3.5f, 3.6f), // TPS 15%
            floatArrayOf(3.1f, 3.5f, 4.0f, 4.2f, 4.5f, 4.7f, 5.0f, 5.2f, 5.4f), // TPS 30%
            floatArrayOf(4.2f, 4.8f, 5.3f, 5.8f, 6.2f, 6.5f, 6.8f, 7.1f, 7.3f), // TPS 45%
            floatArrayOf(5.5f, 6.1f, 6.8f, 7.5f, 8.1f, 8.5f, 8.9f, 9.2f, 9.5f), // TPS 60%
            floatArrayOf(6.8f, 7.5f, 8.3f, 9.2f, 9.8f, 10.3f, 10.8f, 11.2f, 11.5f), // TPS 75%
            floatArrayOf(7.6f, 8.4f, 9.4f, 10.5f, 11.2f, 11.8f, 12.4f, 12.8f, 13.2f), // TPS 90%
            floatArrayOf(8.2f, 9.0f, 10.2f, 11.4f, 12.2f, 12.8f, 13.5f, 14.0f, 14.5f)  // TPS 100%
        )

        for (r in 0..7) {
            for (c in 0..8) {
                workingMap[r][c] = defaultMatrix[r][c]
                originalMap[r][c] = defaultMatrix[r][c]
            }
        }
        undoStack.clear()
        redoStack.clear()
        updateUndoRedoStates()
    }

    private fun loadDefaultDtcCodes() {
        dtcCodes.clear()
        dtcCodes.add(DtcCode("P0113", "IAT Circuit High", "ACTIVE", "HIGH", "Intake Air Temperature Sensor 1 Circuit High Input indicates a wiring break or bad sensor."))
        dtcCodes.add(DtcCode("P0108", "MAP Sensor High Input", "ACTIVE", "MEDIUM", "Manifold Absolute Pressure Circuit High Input shows absolute pressure out of limits."))
        dtcCodes.add(DtcCode("P0122", "TPS Sensor Circuit Low", "PENDING", "LOW", "Throttle Position Sensor Circuit Low signal reading intermittently below limits."))
    }

    private fun loadDefaultFilesList() {
        ecuFiles.clear()
        ecuFiles.add(EcuFile("f1", "MB-01A_Stock_v1.0.ecu", 512, "2026-05-20 10:14", "9F8ETD6C", "STOCK", "Original unmodified factory map configuration for Honda standard engine.", workingMap))
        ecuFiles.add(EcuFile("f2", "MB-01A_Stage1_v1.2.bin", 512, "2026-05-24 14:22", "A182C3D4", "STAGE1", "Optimized Stage 1 fuel delivery and spark advance adjustments for sports exhaust.", workingMap))
        ecuFiles.add(EcuFile("f3", "MB-01A_Race_v2.5.bin", 512, "2026-05-24 18:30", "7A6E5C40", "RACE_TUNED", "Aggressive race mapping with increased fuel limits and elevated rev limiter settings.", workingMap))
    }

    private fun loadDefaultPlugins() {
        plugins.clear()
        plugins.add(EcuPlugin("p1", "Launch Control Extra", "v1.2.0", "MotorBoy Engineering", "Provides specific low-RPM speed lockers for optimized drag surface standard exits.", true, "Launch"))
        plugins.add(EcuPlugin("p2", "Flex Fuel Sensor Module", "v2.1.1", "MotorBoy Engineering", "Integrates ethanol concentration sensors on standard fuel flow vectors on the fly.", true, "Fueling"))
        plugins.add(EcuPlugin("p3", "CAN Logger Monitor", "v1.0.9", "EcuTech Studio", "Advanced diagnostics packet capture utility directly reading custom sensor matrices.", false, "Loggers"))
        plugins.add(EcuPlugin("p4", "Boost Control System Map", "v1.4.2", "MotorBoy Engineering", "Advanced turbocharging control mapping for electronic wastage gates.", false, "Pressure"))
    }

    fun addLog(source: String, message: String, level: String = "INFO") {
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val entry = LogEntry("log_${System.currentTimeMillis()}", timeStr, level, source, message)
        actionLogs.add(0, entry)
        if (actionLogs.size > 200) {
            actionLogs.removeAt(actionLogs.size - 1)
        }
    }

    fun clearActionLogs() {
        actionLogs.clear()
        addLog("ECU_TUNER", "Action logging cleared.")
    }

    fun triggerConnect() {
        viewModelScope.launch {
            if (connectionStatus == "CONNECTED") {
                connectionStatus = "DISCONNECTED"
                addLog("OBD_IFACE", "ECU Disconnected.", "WARN")
            } else {
                connectionStatus = "CONNECTING"
                addLog("OBD_IFACE", "Initializing handshakes with device via $connectionMode...", "INFO")
                delay(1200)
                connectionStatus = "CONNECTED"
                addLog("OBD_IFACE", "ECU Connection established. Keihin Model 16400-K59-A71. Protocol: K-Line.", "SUCCESS")
                addLog("OBD_IFACE", "8-Bit Checksum validation ok.", "SUCCESS")
            }
        }
    }

    fun setCellCoordinate(row: Int, col: Int) {
        selectedRow = row
        selectedCol = col
        selectedRangeRows.clear()
        selectedRangeCols.clear()
    }

    fun toggleRowSelection(row: Int) {
        selectedCol = -1
        selectedRangeCols.clear()
        if (selectedRow == row && selectedRangeRows.contains(row)) {
            selectedRow = -1
            selectedRangeRows.clear()
        } else {
            selectedRow = row
            selectedRangeRows.clear()
            selectedRangeRows.add(row)
        }
    }

    fun toggleColSelection(col: Int) {
        selectedRow = -1
        selectedRangeRows.clear()
        if (selectedCol == col && selectedRangeCols.contains(col)) {
            selectedCol = -1
            selectedRangeCols.clear()
        } else {
            selectedCol = col
            selectedRangeCols.clear()
            selectedRangeCols.add(col)
        }
    }

    fun clearGridSelection() {
        selectedRow = -1
        selectedCol = -1
        selectedRangeRows.clear()
        selectedRangeCols.clear()
    }

    fun checkIsCellSelected(r: Int, c: Int): Boolean {
        if (selectedRow == r && selectedCol == c) return true
        if (selectedRangeRows.contains(r) && selectedCol == -1) return true
        if (selectedRangeCols.contains(c) && selectedRow == -1) return true
        return false
    }

    private fun saveCurrentMapToUndoStack() {
        val backup = Array(8) { FloatArray(9) }
        for (r in 0..7) {
            for (c in 0..8) {
                backup[r][c] = workingMap[r][c]
            }
        }
        undoStack.add(backup)
        if (undoStack.size > 30) undoStack.removeAt(0)
        redoStack.clear()
        updateUndoRedoStates()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            val lastState = undoStack.removeAt(undoStack.size - 1)
            val currentState = Array(8) { FloatArray(9) }
            for (r in 0..7) {
                for (c in 0..8) {
                    currentState[r][c] = workingMap[r][c]
                    workingMap[r][c] = lastState[r][c]
                }
            }
            redoStack.add(currentState)
            updateUndoRedoStates()
            addLog("MAP_ENG", "Undo applied.", "INFO")
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            val futureState = redoStack.removeAt(redoStack.size - 1)
            val currentState = Array(8) { FloatArray(9) }
            for (r in 0..7) {
                for (c in 0..8) {
                    currentState[r][c] = workingMap[r][c]
                    workingMap[r][c] = futureState[r][c]
                }
            }
            undoStack.add(currentState)
            updateUndoRedoStates()
            addLog("MAP_ENG", "Redo applied.", "INFO")
        }
    }

    private fun updateUndoRedoStates() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun updateSelectedCells(delta: Float) {
        saveCurrentMapToUndoStack()
        var modifiedCount = 0
        if (selectedRow != -1 && selectedCol != -1) {
            workingMap[selectedRow][selectedCol] = (workingMap[selectedRow][selectedCol] + delta).coerceIn(0f, 25f)
            modifiedCount++
        } else if (selectedRow != -1) {
            for (c in 0..8) {
                workingMap[selectedRow][c] = (workingMap[selectedRow][c] + delta).coerceIn(0f, 25f)
                modifiedCount++
            }
        } else if (selectedCol != -1) {
            for (r in 0..7) {
                workingMap[r][selectedCol] = (workingMap[r][selectedCol] + delta).coerceIn(0f, 25f)
                modifiedCount++
            }
        }
        if (modifiedCount > 0) {
            addLog("MAP_ENG", "Adjusted $modifiedCount cells by $delta", "INFO")
        }
    }

    fun setMultiplicationSelectedCells(multiplier: Float) {
        saveCurrentMapToUndoStack()
        var modifiedCount = 0
        if (selectedRow != -1 && selectedCol != -1) {
            workingMap[selectedRow][selectedCol] = (workingMap[selectedRow][selectedCol] * multiplier).coerceIn(0f, 25f)
            modifiedCount++
        } else if (selectedRow != -1) {
            for (c in 0..8) {
                workingMap[selectedRow][c] = (workingMap[selectedRow][c] * multiplier).coerceIn(0f, 25f)
                modifiedCount++
            }
        } else if (selectedCol != -1) {
            for (r in 0..7) {
                workingMap[r][selectedCol] = (workingMap[r][selectedCol] * multiplier).coerceIn(0f, 25f)
                modifiedCount++
            }
        }
        if (modifiedCount > 0) {
            addLog("MAP_ENG", "Multiplied $modifiedCount cells by $multiplier", "INFO")
        }
    }

    fun setSmoothSelectedRegion() {
        saveCurrentMapToUndoStack()
        addLog("MAP_ENG", "Bilinear local smoothing applied onto mapping sector.", "SUCCESS")
        for (r in 1..6) {
            for (c in 1..7) {
                if (selectedRow == -1 && selectedCol == -1 || checkIsCellSelected(r, c)) {
                    val surroundingAvg = (
                        workingMap[r-1][c] + workingMap[r+1][c] +
                        workingMap[r][c-1] + workingMap[r][c+1]
                    ) / 4f
                    workingMap[r][c] = (workingMap[r][c] * 0.4f + surroundingAvg * 0.6f).coerceIn(0f, 25f)
                }
            }
        }
    }

    fun resetCurMap() {
        saveCurrentMapToUndoStack()
        resetToDefaultMaps()
        addLog("MAP_ENG", "Reset current grid map values to default.", "WARN")
    }

    fun togglePlugin(id: String) {
        val index = plugins.indexOfFirst { it.id == id }
        if (index != -1) {
            val pl = plugins[index]
            val newState = !pl.isEnabled
            plugins[index] = pl.copy(isEnabled = newState)
            addLog("PLUG_ENG", "Plugin '${pl.name}' toggled ${if (newState) "ENABLED" else "DISABLED"}.", "INFO")
        }
    }

    fun scanDtc() {
        viewModelScope.launch {
            addLog("OBD_IFACE", "Initiating DTC Sweep...", "INFO")
            delay(1000)
            loadDefaultDtcCodes()
            addLog("OBD_IFACE", "DTC Sweep Complete. Found ${dtcCodes.size} errors.", "WARN")
        }
    }

    fun clearDtc() {
        viewModelScope.launch {
            addLog("OBD_IFACE", "Triggering Active Diagnostic Trouble Error erase sequence...", "INFO")
            delay(1200)
            dtcCodes.clear()
            addLog("OBD_IFACE", "DTC Erase successful. Active ECU codes: 0.", "SUCCESS")
        }
    }

    fun triggerFlashECU(onComplete: () -> Unit) {
        viewModelScope.launch {
            addLog("FLASH_ENG", "Locking write threads. Reading original safety checksum...", "INFO")
            delay(800)
            addLog("FLASH_ENG", "Verifying battery voltage: ${batteryVoltage}V (Safe threshold >= ${batteryThresholdVolt}V)... Checked.", "INFO")
            delay(500)
            addLog("FLASH_ENG", "Erasing flash sector (128KB mappings logic block)... Complete.", "INFO")
            delay(700)
            addLog("FLASH_ENG", "Writing new maps. 8-Bit physical segment calculation initialized...", "INFO")
            delay(1000)
            
            // Calculate pseudo checksum
            var aggregateSum = 0
            for (r in 0..7) {
                for (c in 0..8) {
                    aggregateSum += (workingMap[r][c] * 10f).toInt()
                }
            }
            val checkCalc = (0x100 - (aggregateSum and 0xFF)) and 0xFF
            val calculatedChecksumStr = "0x" + checkCalc.toString(16).uppercase()

            if (autoChecksumCorrection) {
                addLog("FLASH_ENG", "Verifying write CRC... Auto checksum correction ACTIVE.", "INFO")
                addLog("FLASH_ENG", "Calculated Block Checksum: $calculatedChecksumStr [OK] (Auto-Corrected block segment padding)", "SUCCESS")
            } else {
                addLog("FLASH_ENG", "Verifying write CRC... Auto checksum correction DISABLED.", "WARN")
                val originalClean = originalChecksum.replace("0x", "").uppercase()
                val currentClean = checkCalc.toString(16).uppercase()
                if (originalClean == currentClean) {
                    addLog("FLASH_ENG", "Calculated Block Checksum: $calculatedChecksumStr matches original (0x$originalClean) [OK]", "SUCCESS")
                } else {
                    addLog("FLASH_ENG", "WARNING: Checksum mismatch! Original: 0x$originalClean, Calculated: $calculatedChecksumStr. Proceeding anyway (Correction off)", "WARN")
                }
            }
            delay(500)
            addLog("FLASH_ENG", "Firmware flash successful. Cycling ECM relays into normal cycle.", "SUCCESS")
            onComplete()
        }
    }

    fun loadFromFile(file: EcuFile) {
        saveCurrentMapToUndoStack()
        originalChecksum = file.checksum
        for (r in 0..7) {
            for (c in 0..8) {
                workingMap[r][c] = file.values[r][c]
                originalMap[r][c] = file.values[r][c]
            }
        }
        addLog("FILE_ENG", "Loaded ECU Working map file '${file.name}'. Sector Checksum: ${file.checksum}", "SUCCESS")
    }

    fun performBackup(onBackupDone: (String) -> Unit) {
        viewModelScope.launch {
            addLog("FILE_ENG", "Starting high-symmetry binary backup read of original map block...", "INFO")
            delay(1500)
            val timeStr = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(Date())
            val backupName = "MB-01A_Backup_$timeStr.ecu"
            
            // Copy array
            val newValues = Array(8) { FloatArray(9) }
            for (r in 0..7) {
                for (c in 0..8) {
                    newValues[r][c] = workingMap[r][c]
                }
            }
            val b = EcuFile("fb_${System.currentTimeMillis()}", backupName, 512, "2026-05-24 20:30", "EE6B91FF", "MOCK_BACKUP", "Safety backup of previous configuration before re-flash.", newValues)
            ecuFiles.add(0, b)
            addLog("FILE_ENG", "Flash original block read successful. Generated: $backupName", "SUCCESS")
            onBackupDone(backupName)
        }
    }

    private fun startTelemetrySimulation() {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch {
            var simStep = 0f
            while (isActive) {
                if (connectionStatus == "CONNECTED" && isSimulatingEngineRun) {
                    simStep += 0.15f
                    // Organically sweeping RPM between normal 1200 idle and peak throttle values
                    val baseThrottleFactor = tps / 100f
                    val targetRpm = 1200f + (baseThrottleFactor * 7800f) + (sin(simStep * 0.4f) * 180f)
                    
                    // Smoothly interpolate RPM
                    rpm = (rpm * 0.7f + targetRpm * 0.3f).coerceIn(0f, 9500f)
                    
                    // Battery voltage slightly fluctuates depending on RPM load
                    batteryVoltage = (13.7f + (rpm / 9000f) * 0.4f + (sin(simStep * 1.5f) * 0.08f)).coerceIn(12.0f, 14.5f)
                    
                    // ECT slightly climbs when high RPM, stabilized by Fan Control
                    if (rpm > 3000f) {
                        ect += 0.12f
                    } else {
                        ect -= 0.05f
                    }
                    if (ect >= 92f) {
                        addLog("ECU_MON", "ECT reached 92°C. Radiator Cooling Fan relay TRIGGERED CLOSE.", "WARN")
                        ect = 88f
                    }
                    ect = ect.coerceIn(75f, 95f)

                    // MAP kPa scales with throttle input
                    mapKpa = (22f + baseThrottleFactor * 78f + (sin(simStep * 0.8f) * 2f)).coerceIn(15f, 110f)

                    // AFR fluctuates to seek target stoic 14.7, going rich on Throttle enrichment
                    afr = if (baseThrottleFactor > 0.6f) {
                        (12.2f + sin(simStep * 2f) * 0.15f) // Rich power mixture
                    } else {
                        (14.7f + sin(simStep * 1.2f) * 0.2f) // Closed loop seek
                    }.coerceIn(10.0f, 18.0f)

                    // Spark ignition timing advances with RPM and lower throttle
                    ignitionTiming = (12f + (rpm / 1000f) * 3.2f - baseThrottleFactor * 8f).coerceIn(5f, 42f)

                    // Injection time depends directly on RPM multiplier, MAP, and loaded cell values
                    val currentCellVal = getClosestMapValue(rpm, tps)
                    injectionTime = currentCellVal.coerceIn(1f, 25f)
                    
                    // Duty cycle is injection timing times (RPM / 1200f)
                    dutyCycle = ((injectionTime * rpm) / 1000f).coerceIn(0f, 98f)
                    
                    // Gradually fluctuate Intake Air Temp
                    iat = (30f + sin(simStep * 0.08f) * 2f).coerceIn(25f, 45f)
                } else {
                    // Engine standby states
                    rpm = 0f
                    afr = 0f
                    ignitionTiming = 0f
                    injectionTime = 0f
                    dutyCycle = 0f
                    mapKpa = 98.2f
                    batteryVoltage = (12.4f + sin(simStep * 0.05f) * 0.03f).coerceIn(11.8f, 13.0f)
                }
                delay(120)
            }
        }
    }

    private fun getClosestMapValue(currentRpm: Float, currentTps: Float): Float {
        // Find grid proximity index
        val rIdx = tpsAxis.indexOfFirst { it >= currentTps }.coerceIn(0, 7)
        val cIdx = rpmAxis.indexOfFirst { it >= currentRpm }.coerceIn(0, 8)
        return workingMap[rIdx][cIdx]
    }

    override fun onCleared() {
        telemetryJob?.cancel()
        super.onCleared()
    }
}
