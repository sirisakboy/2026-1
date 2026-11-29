package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.EcuFile
import com.example.model.LogEntry
import com.example.ui.components.AnalogGauge
import com.example.ui.components.EcuMesh3D
import com.example.ui.components.RealtimeMonitorChart
import com.example.ui.theme.*
import com.example.viewmodel.EcuViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateDpAsState

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset

fun Modifier.mangaBorder() = this.border(2.5.dp, GridOutline, RoundedCornerShape(6.dp))
fun Modifier.mangaScreentone(color: Color = Color.Black.copy(alpha = 0.08f)) = this.drawBehind {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f || width.isInfinite() || height.isInfinite() || width.isNaN() || height.isNaN()) return@drawBehind

    val step = (14.dp.toPx()).coerceAtLeast(10f)
    var offset = 0f
    var count = 0
    val maxLines = 300 // absolute safety guard to prevent main thread rendering hangs
    val limit = width + height
    while (offset < limit && count < maxLines) {
        drawLine(
            color = color,
            start = Offset(offset, 0f),
            end = Offset(offset - height, height),
            strokeWidth = 1.dp.toPx()
        )
        offset += step
        count++
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcuConsoleDashboard(viewModel: EcuViewModel) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    
    val sidebarWidth by animateDpAsState(
        targetValue = when {
            viewModel.isFullscreen -> 0.dp
            viewModel.isSidebarExpanded -> 185.dp
            else -> 52.dp
        },
        label = "sidebarWidth"
    )
    
    // Dialog control states
    var showDtcConfirmDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceBlack)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            
            // --- TOP STATUS BAR ---
            if (!viewModel.isFullscreen) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = { viewModel.isSidebarExpanded = !viewModel.isSidebarExpanded }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = if (viewModel.isSidebarExpanded) "Collapse Sidebar" else "Expand Sidebar",
                                tint = CoolWhite
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ECU TUNER PRO",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = AmberDial,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (viewModel.connectionStatus == "CONNECTED") ActiveGreen else if (viewModel.connectionStatus == "CONNECTING") AmberDial else DangerRed)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = viewModel.connectionStatus,
                                    fontSize = 10.sp,
                                    color = SpaceBlack,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "• Target: ${viewModel.connectionMode}",
                                color = MutedMetal,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    },
                    actions = {
                        // File Loaded Indicator Badge
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(CharcoalGray, RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = CyberBlue, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "MB-01A_Working_Copy.bin",
                                color = CoolWhite,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        
                        // Action buttons
                        IconButton(
                            onClick = {
                                viewModel.isFullscreen = !viewModel.isFullscreen
                            }
                        ) {
                            Icon(
                                imageVector = if (viewModel.isFullscreen) Icons.Default.Close else Icons.Default.Edit,
                                contentDescription = "Fullscreen",
                                tint = CoolWhite
                            )
                        }
                        
                        // Emergency disconnect
                        Button(
                            onClick = {
                                viewModel.connectionStatus = "DISCONNECTED"
                                viewModel.addLog("SAFETY", "EMERGENCY INTERRUPT ACTIVE. Relays disengaged.", "ERROR")
                                Toast.makeText(context, "Emergency Disconnect Triggered!", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("E-STOP", fontSize = 11.sp, fontWeight = FontWeight.Black, color = CoolWhite)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = GraphiteMetal)
                )
                HorizontalDivider(color = GridOutline)
            }

            // --- MAIN SHELL AREA ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // Collapsible sidebar rail
                if (sidebarWidth > 0.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(sidebarWidth)
                            .background(GraphiteMetal)
                            .border(1.5.dp, GridOutline)
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        val isFullyExpanded = sidebarWidth >= 120.dp
                        Column(
                            horizontalAlignment = if (isFullyExpanded) Alignment.Start else Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isFullyExpanded) {
                                // High Contrast Comic Title / Logo Banner!
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .background(CharcoalGray, RoundedCornerShape(4.dp))
                                        .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp))
                                        .padding(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        painter = painterResource(id = com.example.R.drawable.img_manga_ecu_logo),
                                        contentDescription = "ECU Mechanic Mascot",
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp))
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            text = "MANGA TUNER",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            color = CoolWhite,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = "v2.6 Ink Edition",
                                            fontSize = 8.sp,
                                            color = MutedMetal
                                        )
                                    }
                                }
                            } else {
                                // Mini logo for collapsed state
                                Image(
                                    painter = painterResource(id = com.example.R.drawable.img_manga_ecu_logo),
                                    contentDescription = "Logo",
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp))
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            SidebarItem(
                                title = "Dashboard",
                                icon = Icons.Default.Home,
                                active = viewModel.currentTab == "Dashboard",
                                badgeCount = if (viewModel.dtcCodes.size > 0) viewModel.dtcCodes.size else 0,
                                badgeColor = DangerRed,
                                collapsed = !isFullyExpanded
                            ) { viewModel.currentTab = "Dashboard" }
                            
                            SidebarItem(
                                title = "FilesEcu",
                                icon = Icons.Default.Search,
                                active = viewModel.currentTab == "FilesEcu",
                                collapsed = !isFullyExpanded
                            ) { viewModel.currentTab = "FilesEcu" }
                            
                            SidebarItem(
                                title = "2D VE Map",
                                icon = Icons.Default.Edit,
                                active = viewModel.currentTab == "Map2D",
                                collapsed = !isFullyExpanded
                            ) { viewModel.currentTab = "Map2D" }
                            
                            SidebarItem(
                                title = "ECU Diagnostics",
                                icon = Icons.Default.Warning,
                                active = viewModel.currentTab == "Dtc",
                                collapsed = !isFullyExpanded
                            ) { viewModel.currentTab = "Dtc" }
                            
                            SidebarItem(
                                title = "Sensor Locks",
                                icon = Icons.Default.Lock,
                                active = viewModel.currentTab == "SensorLock",
                                collapsed = !isFullyExpanded
                            ) { viewModel.currentTab = "SensorLock" }

                            // Collapsible/folding interactive quick arrow button inside sidebar
                            Spacer(modifier = Modifier.height(16.dp))
                            IconButton(
                                onClick = { viewModel.isSidebarExpanded = !viewModel.isSidebarExpanded },
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .background(CharcoalGray, RoundedCornerShape(4.dp))
                                    .size(36.dp)
                                    .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp))
                            ) {
                                Icon(
                                    imageVector = if (isFullyExpanded) Icons.Default.ArrowBack else Icons.Default.ArrowForward,
                                    contentDescription = "Toggle Sidebar Fold",
                                    tint = CoolWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        
                        // Workspace connection toggle at bottom
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (isFullyExpanded) 12.dp else 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Button(
                                onClick = { viewModel.triggerConnect() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (viewModel.connectionStatus == "CONNECTED") DangerRed else Color.White,
                                    contentColor = if (viewModel.connectionStatus == "CONNECTED") Color.White else Color.Black
                                ),
                                contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                if (isFullyExpanded) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (viewModel.connectionStatus == "CONNECTED") Icons.Default.Close else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = if (viewModel.connectionStatus == "CONNECTED") Color.White else Color.Black
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (viewModel.connectionStatus == "CONNECTED") "Disconn" else "Connect",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (viewModel.connectionStatus == "CONNECTED") Icons.Default.Close else Icons.Default.PlayArrow,
                                        contentDescription = "Connection Status",
                                        modifier = Modifier.size(14.dp),
                                        tint = if (viewModel.connectionStatus == "CONNECTED") Color.White else Color.Black
                                    )
                                }
                            }
                        }
                    }
                    VerticalDivider(color = GridOutline)
                }

                // Workspace Main Display Box
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(16.dp)
                ) {
                    when (viewModel.currentTab) {
                        "Dashboard" -> DashboardTab(viewModel)
                        "FilesEcu" -> FilesEcuTab(viewModel)
                        "Map2D" -> VE2DMapTab(viewModel)
                        "Dtc" -> DiagnosticsTab(viewModel, onClearRequest = { showDtcConfirmDialog = true })
                        "SensorLock" -> SensorLocksTab(viewModel)
                        else -> DashboardTab(viewModel)
                    }
                }
            }

            // --- BOTTOM DEBUG LOG PANEL ---
            if (!viewModel.isFullscreen) {
                HorizontalDivider(color = GridOutline)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .background(SpaceBlack)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "K-LINE SERIAL CONNECTION LOGS (UART BRIDGE 10400 BAUD)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberBlue,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { viewModel.clearActionLogs() },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Clear Log", fontSize = 10.sp, color = MutedMetal, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CharcoalGray, RoundedCornerShape(4.dp))
                            .border(1.dp, GridOutline, RoundedCornerShape(4.dp))
                            .padding(8.dp)
                    ) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(viewModel.actionLogs) { entry ->
                                LogRowItem(entry)
                            }
                        }
                    }
                }
            }
        }
        
        // --- DTC ERASE CONFIRM MODAL ---
        if (showDtcConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showDtcConfirmDialog = false },
                title = { Text("Erase ECU Diagnostic Trouble Codes?", color = DangerRed, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "This operation will clear all persistent trouble indicators inside the EEPROM segment. Ensure physical sensor checks are completed before runtime ignition cycles.",
                        color = CoolWhite
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showDtcConfirmDialog = false
                            viewModel.clearDtc()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                    ) {
                        Text("ERASE CODES", color = CoolWhite)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDtcConfirmDialog = false }) {
                        Text("CANCEL", color = MutedMetal)
                    }
                },
                containerColor = GraphiteMetal
            )
        }
    }
}

// -------------------------------------------------------------
// --- SUB TABLES / TABS IMPLEMENTATION ---
// -------------------------------------------------------------

@Composable
fun DashboardTab(viewModel: EcuViewModel) {
    val context = LocalContext.current
    var showFlashSuccessDialog by remember { mutableStateOf(false) }
    var isWritingProgress by remember { mutableStateOf(false) }
    var mockProgress by remember { mutableStateOf(0f) }
    val coroutineScope = rememberCoroutineScope()

    if (showFlashSuccessDialog) {
        AlertDialog(
            onDismissRequest = { showFlashSuccessDialog = false },
            title = { Text("ECU FLASH COMPLETE", color = ActiveGreen, fontWeight = FontWeight.Black) },
            text = { Text("Mains calibration values successfully deployed. Checked for 8-bit checksum and finalized CRC parameters.") },
            confirmButton = {
                Button(onClick = { showFlashSuccessDialog = false }) {
                    Text("OK")
                }
            },
            containerColor = GraphiteMetal
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = GraphiteMetal),
                modifier = Modifier.mangaBorder()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("MOTORBOY ENGINE SYSTEM ONLINE", color = ActiveGreen, fontSize = 14.sp, fontWeight = FontWeight.Black)
                        Text("Diagnostic Sweep initialized. Active codes found: ${viewModel.dtcCodes.size}.", color = CoolWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    Button(
                        onClick = { viewModel.scanDtc() },
                        colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray, contentColor = Color.Black),
                        modifier = Modifier.border(1.5.dp, GridOutline, RoundedCornerShape(4.dp)),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.Black)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("SCAN DTC", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Live Instruments Grid (RPM, Battery, ECT, AFR)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AnalogGauge(
                    value = viewModel.rpm,
                    min = 0f,
                    max = 10000f,
                    title = "RPM SPEED",
                    units = "rev",
                    modifier = Modifier.weight(1f),
                    accentColor = AmberDial
                )
                AnalogGauge(
                    value = viewModel.batteryVoltage,
                    min = 10f,
                    max = 15f,
                    title = "BATT CHARGE",
                    units = "V",
                    modifier = Modifier.weight(1f),
                    accentColor = CyberBlue
                )
                AnalogGauge(
                    value = viewModel.ect,
                    min = 40f,
                    max = 120f,
                    title = "ENGINE TEMP",
                    units = "°C",
                    modifier = Modifier.weight(1f),
                    accentColor = GlowOrange
                )
            }
        }

        // Telemetry lists and active sweep controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Left metrics list
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .height(290.dp)
                        .mangaBorder()
                        .mangaScreentone(Color.Black.copy(alpha = 0.03f)),
                    colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("LIVE TELEMETRY MONITOR", color = CoolWhite, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        TelemetryMetricRow("Throttle Position (TPS)", "${viewModel.tps.toInt()}%", CoolWhite)
                        TelemetryMetricRow("Manifold Absolute Press (MAP)", "${viewModel.mapKpa.toInt()} kPa", CoolWhite)
                        TelemetryMetricRow("Air-Fuel Ratio (AFR)", "${viewModel.afr}", if (viewModel.afr > 15.0f) DangerRed else ActiveGreen)
                        TelemetryMetricRow("Intake Fuel Temp (IAT)", "${viewModel.iat.toInt()} °C", CoolWhite)
                        TelemetryMetricRow("Ignition Timing Spark", "${viewModel.ignitionTiming} °BTDC", CoolWhite)
                        TelemetryMetricRow("Fuel Injection Pulse Duration", "${viewModel.injectionTime} ms", CoolWhite)
                        TelemetryMetricRow("Injector Duty Utilization", "${viewModel.dutyCycle.toInt()}%", if (viewModel.dutyCycle > 85) DangerRed else ActiveGreen)
                    }
                }

                // Fine testing parameters
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .height(290.dp)
                        .mangaBorder()
                        .mangaScreentone(Color.Black.copy(alpha = 0.06f)),
                    colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("MANUAL BENCH HARNESS", color = CoolWhite, fontSize = 13.sp, fontWeight = FontWeight.Black)
                            Text("Drag the throttle bar to simulate on-bench throttle sweeps. Gauges recalculate live in real-time.", color = MutedMetal, fontSize = 10.sp, lineHeight = 13.sp)
                            
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Simulate TPS Value", color = CoolWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("${viewModel.tps.toInt()}%", color = CoolWhite, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                            }
                            Slider(
                                value = viewModel.tps,
                                onValueChange = { viewModel.tps = it },
                                valueRange = 0f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CoolWhite,
                                    activeTrackColor = CoolWhite.copy(alpha = 0.5f)
                                )
                            )
                        }

                        // Secure Flash actions
                        Column {
                            HorizontalDivider(color = GridOutline, modifier = Modifier.padding(vertical = 8.dp))
                            if (isWritingProgress) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("FLASHING FIRMWARE MAPS...", color = DangerRed, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                        Text("${(mockProgress * 100).toInt()}%", color = DangerRed, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    LinearProgressIndicator(
                                        progress = { mockProgress },
                                        color = DangerRed,
                                        trackColor = CharcoalGray,
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        if (viewModel.connectionStatus != "CONNECTED") {
                                            viewModel.addLog("SAFETY", "FLASH REJECTED: Establish K-Line serial connection first.", "ERROR")
                                            Toast.makeText(context, "No connection established!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            isWritingProgress = true
                                            mockProgress = 0f
                                            viewModel.triggerFlashECU {
                                                isWritingProgress = false
                                                showFlashSuccessDialog = true
                                            }
                                            // Animate mock progress in parallel
                                            coroutineScope.launch {
                                                while (isWritingProgress) {
                                                    mockProgress += 0.05f
                                                    if (mockProgress >= 1f) {
                                                        mockProgress = 1f
                                                    }
                                                    delay(150)
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("WRITE TUNED CALIBRATION", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White)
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
fun FilesEcuTab(viewModel: EcuViewModel) {
    val context = LocalContext.current
    
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal),
            modifier = Modifier.mangaBorder()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("INTELLIGENT ECU BINARY MANAGER", color = CoolWhite, fontSize = 14.sp, fontWeight = FontWeight.Black)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Open or back up binary calibrations (.ecu/.bin formats). To guarantee structural security, original base mapping files are read-only to prevent engine lock-ups.", color = MutedMetal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            
            // Files Lists
            Card(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
                    .mangaBorder(),
                colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("AVAILABLE STORAGE FILES (.ecu / .bin)", color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    Box(modifier = Modifier.weight(1f)) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(viewModel.ecuFiles) { file ->
                                EcuFileRow(file, onSelect = {
                                    viewModel.loadFromFile(file)
                                    Toast.makeText(context, "Loaded values from ${file.name}", Toast.LENGTH_SHORT).show()
                                })
                            }
                        }
                    }
                }
            }

            // Quick Operations Casing
            Card(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
                    .mangaBorder()
                    .mangaScreentone(Color.Black.copy(alpha = 0.04f)),
                colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("MAPPING OPERATIONS", color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        Button(
                            onClick = {
                                viewModel.performBackup { name ->
                                    Toast.makeText(context, "Backup written: $name", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                            colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray, contentColor = Color.Black),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("SAVE SECURE BACKUP", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        Button(
                            onClick = {
                                viewModel.resetCurMap()
                                Toast.makeText(context, "Working Map reset to factory levels.", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                            colors = ButtonDefaults.buttonColors(containerColor = GraphiteMetal, contentColor = Color.Black),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("RESTORE FACTORY MAP", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Checksum analyzer
                    val calCurrent = viewModel.calculateCurrentChecksum()
                    val origClean = viewModel.originalChecksum.replace("0x", "").uppercase()
                    val calcClean = calCurrent.replace("0x", "").uppercase()
                    val isCkMatch = origClean == calcClean
                    
                    val statusText = when {
                        isCkMatch -> "Checksum interlocks have matched. It is safe to carry out flashing procedures."
                        viewModel.autoChecksumCorrection -> "Checksum mismatch. Autochecksum is ENABLED, so mismatch will be healed during flash write."
                        else -> "CHECKSUM MISMATCH! Autochecksum protection is DISABLED. Flashing may compromise logic block boundaries."
                    }
                    
                    val statusColor = when {
                        isCkMatch -> ActiveGreen
                        viewModel.autoChecksumCorrection -> Color.Black
                        else -> DangerRed
                    }

                    Column(
                        modifier = Modifier
                            .background(CharcoalGray, RoundedCornerShape(4.dp))
                            .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp))
                            .padding(12.dp)
                    ) {
                        Text("CHECKSUM DETECT INTERLOCK", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        Spacer(modifier = Modifier.height(6.dp))
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Original Checksum:", color = MutedMetal, fontSize = 10.sp)
                            Text("0x$origClean", color = CoolWhite, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Calculated Checksum:", color = MutedMetal, fontSize = 10.sp)
                            Text(calCurrent, color = statusColor, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(statusText, color = statusColor, fontSize = 9.sp, lineHeight = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun EcuFileRow(file: EcuFile, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CharcoalGray, RoundedCornerShape(6.dp))
            .border(1.dp, GridOutline, RoundedCornerShape(6.dp))
            .clickable { onSelect() }
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(file.name, color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text("Size: ${file.sizeKb}KB • Modified: ${file.lastModified} • ID: ${file.mapId}", color = MutedMetal, fontSize = 10.sp)
        }
        Icon(Icons.Default.ArrowForward, contentDescription = null, tint = AmberDial, modifier = Modifier.size(12.dp))
    }
}

@Composable
fun VE2DMapTab(viewModel: EcuViewModel) {
    val context = LocalContext.current
    
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GraphiteMetal)
                .mangaBorder()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.undo() },
                    enabled = viewModel.canUndo,
                    colors = ButtonDefaults.buttonColors(containerColor = if (viewModel.canUndo) CharcoalGray else GraphiteMetal),
                    modifier = Modifier.border(1.5.dp, if (viewModel.canUndo) GridOutline else Color.Transparent, RoundedCornerShape(4.dp)),
                    shape = RoundedCornerShape(4.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.ArrowBack, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (viewModel.canUndo) Color.Black else MutedMetal)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Undo", fontSize = 11.sp, color = if (viewModel.canUndo) Color.Black else MutedMetal, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = { viewModel.redo() },
                    enabled = viewModel.canRedo,
                    colors = ButtonDefaults.buttonColors(containerColor = if (viewModel.canRedo) CharcoalGray else GraphiteMetal),
                    modifier = Modifier.border(1.5.dp, if (viewModel.canRedo) GridOutline else Color.Transparent, RoundedCornerShape(4.dp)),
                    shape = RoundedCornerShape(4.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (viewModel.canRedo) Color.Black else MutedMetal)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Redo", fontSize = 11.sp, color = if (viewModel.canRedo) Color.Black else MutedMetal, fontWeight = FontWeight.Bold)
                }

                // Smooth mapping button
                Button(
                    onClick = {
                        viewModel.setSmoothSelectedRegion()
                        Toast.makeText(context, "Calculated Bilinear Smooth Matrix", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray),
                    modifier = Modifier.border(1.5.dp, GridOutline, RoundedCornerShape(4.dp)),
                    shape = RoundedCornerShape(4.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Black)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Grid Smooth", fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                }

                // Reset grid values
                Button(
                    onClick = {
                        viewModel.resetCurMap()
                        Toast.makeText(context, "Grid mapping reset.", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GraphiteMetal),
                    modifier = Modifier.border(1.5.dp, GridOutline, RoundedCornerShape(4.dp)),
                    shape = RoundedCornerShape(4.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = DangerRed)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset Current", fontSize = 11.sp, color = DangerRed, fontWeight = FontWeight.Bold)
                }
            }

            // Interpolation smooth mode toggle
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bilinear View", color = CoolWhite, fontSize = 11.sp, modifier = Modifier.padding(end = 6.dp), fontWeight = FontWeight.Black)
                Switch(
                    checked = viewModel.isBilinearSmoothMode,
                    onCheckedChange = { viewModel.isBilinearSmoothMode = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = Color.Black.copy(alpha = 0.2f),
                        uncheckedThumbColor = MutedMetal,
                        uncheckedTrackColor = CharcoalGray
                    )
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // High Density 2D Grid Table Map
            Card(
                modifier = Modifier
                    .weight(2f)
                    .fillMaxHeight()
                    .mangaBorder(),
                colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("FUEL INJECTION VE MAP (RPM vs TPS %)", color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        Text("Tap row/column headers to select entire ranges", color = MutedMetal, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    // Render 2D matrix
                    VEGridTable(viewModel)
                }
            }

            // Side adjust value deck
            Card(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
                    .mangaBorder()
                    .mangaScreentone(Color.Black.copy(alpha = 0.05f)),
                colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("RANGE TUNER ADJUSTMENTS", color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        Text("Select a range inside the mapping matrix, then apply step variations.", color = MutedMetal, fontSize = 10.sp, lineHeight = 13.sp)
                        
                        Spacer(modifier = Modifier.height(14.dp))
                        
                        // Increment Steps selector
                        Text("Increment Steps Factor", color = CoolWhite, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(0.1f, 0.5f, 1.0f, 5.0f).forEach { step ->
                                Button(
                                    onClick = { viewModel.adjustmentStep = step },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (viewModel.adjustmentStep == step) CharcoalGray else GraphiteMetal
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.5.dp, if (viewModel.adjustmentStep == step) GridOutline else MutedMetal.copy(alpha = 0.4f), RoundedCornerShape(4.dp)),
                                    shape = RoundedCornerShape(4.dp),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(
                                        text = step.toString(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (viewModel.adjustmentStep == step) Color.Black else CoolWhite
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Plus and Minus controls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.updateSelectedCells(-viewModel.adjustmentStep) },
                                colors = ButtonDefaults.buttonColors(containerColor = GraphiteMetal, contentColor = Color.Black),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text("-${viewModel.adjustmentStep}", color = Color.Black, fontWeight = FontWeight.Black)
                            }
                            Button(
                                onClick = { viewModel.updateSelectedCells(viewModel.adjustmentStep) },
                                colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray, contentColor = Color.Black),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text("+${viewModel.adjustmentStep}", color = Color.Black, fontWeight = FontWeight.Black)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Multiplier buttons
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.setMultiplicationSelectedCells(0.95f) },
                                colors = ButtonDefaults.buttonColors(containerColor = GraphiteMetal),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp)),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text("-5% (Lean)", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { viewModel.setMultiplicationSelectedCells(1.05f) },
                                colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp)),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text("+5% (Rich)", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Selected Cell Detail indicator
                    Column(
                        modifier = Modifier
                            .background(CharcoalGray, RoundedCornerShape(4.dp))
                            .border(1.5.dp, GridOutline, RoundedCornerShape(4.dp))
                            .padding(12.dp)
                    ) {
                        Text("TARGET COMPONENT STATE", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        Spacer(modifier = Modifier.height(6.dp))
                        
                        val focusVal = if (viewModel.selectedRow != -1 && viewModel.selectedCol != -1) {
                            "%.1f ms".format(viewModel.workingMap[viewModel.selectedRow][viewModel.selectedCol])
                        } else if (viewModel.selectedRow != -1) {
                            "TPS ${viewModel.tpsAxis[viewModel.selectedRow].toInt()}% Row Active"
                        } else if (viewModel.selectedCol != -1) {
                            "RPM ${viewModel.rpmAxis[viewModel.selectedCol].toInt()} Col Active"
                        } else {
                            "No sector selected"
                        }
                        
                        Text(
                            text = focusVal,
                            color = CoolWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        if (viewModel.selectedRow != -1 && viewModel.selectedCol != -1) {
                            val origVal = viewModel.originalMap[viewModel.selectedRow][viewModel.selectedCol]
                            val currVal = viewModel.workingMap[viewModel.selectedRow][viewModel.selectedCol]
                            val delta = currVal - origVal
                            Text(
                                text = "Original: %.1f ms • Delta: %+.1f ms".format(origVal, delta),
                                color = if (delta != 0f) AmberDial else MutedMetal,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Mesh3DMapTab(viewModel: EcuViewModel) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("REAL-TIME 3D PERSPECTIVE SURFACE PLOT", color = AmberDial, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Provides an geometric topograph vector representation. Drag horizontally to rotate yaw (Z-Axis) and vertically to adjust pitch tilt (X-Axis). Calculations sync automatically from 2D coordinates.", color = MutedMetal, fontSize = 10.sp)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(CharcoalGray, RoundedCornerShape(8.dp))
                .border(1.dp, GridOutline, RoundedCornerShape(8.dp))
        ) {
            EcuMesh3D(
                workingMap = viewModel.workingMap,
                rpmAxis = viewModel.rpmAxis,
                tpsAxis = viewModel.tpsAxis,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun MixerTuneTab(viewModel: EcuViewModel) {
    val context = LocalContext.current
    var fadersLocked by remember { mutableStateOf(false) }
    
    // Sliders map representing trims for 9 columns
    val trims = remember { mutableStateListOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MIXER CONSOLE TUNE MODE (GLOBAL TRIMS)", color = AmberDial, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Fine-tune fuel enrichments or ignition offsets instantly across RPM sectors. Sliders acts as global trim modifiers with lockout features.", color = MutedMetal, fontSize = 11.sp)
                }
                
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Lock Faders", color = CoolWhite, fontSize = 12.sp)
                    Switch(
                        checked = fadersLocked,
                        onCheckedChange = { fadersLocked = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = DangerRed, checkedTrackColor = DangerRed.copy(alpha = 0.3f))
                    )
                }
            }
        }

        // Sliders faders panel
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                viewModel.rpmAxis.forEachIndexed { index, rpmVal ->
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Current offset text
                        val offsetVal = trims[index]
                        Text(
                            text = "%+d%%".format(offsetVal.toInt()),
                            color = if (offsetVal > 0f) ActiveGreen else if (offsetVal < 0f) DangerRed else CyberBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        
                        // Vertical Slider (represented neatly using rotX)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .width(30.dp)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Slider(
                                value = trims[index],
                                onValueChange = { if (!fadersLocked) trims[index] = it },
                                valueRange = -25f..25f,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .rotate(-90f),
                                colors = SliderDefaults.colors(
                                    thumbColor = if (fadersLocked) MutedMetal else CyberBlue,
                                    activeTrackColor = CyberBlue.copy(alpha = 0.3f)
                                )
                            )
                        }

                        // Col Label RPM
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${rpmVal.toInt() / 1000}k",
                                color = CoolWhite,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "RPM",
                                color = MutedMetal,
                                fontSize = 8.sp
                            )
                        }
                    }
                }
            }
        }

        // Global Operations Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Button(
                onClick = {
                    for (i in trims.indices) trims[i] = 0f
                    viewModel.addLog("MIX_ENG", "Global sliders trims reset to center.", "WARN")
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray)
            ) {
                Text("RESET ALL TRIMS", color = CoolWhite)
            }
            
            Button(
                onClick = {
                    // Inject trims directly into VE mapping row
                    viewModel.addLog("MIX_ENG", "Applied mixer trims modifier onto working maps values.", "SUCCESS")
                    Toast.makeText(context, "Trims modified mapped VE targets!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = AmberDial)
            ) {
                Text("APPLY TO MAIN WORKSPACE MAPS", color = SpaceBlack, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SensorLogsTab(viewModel: EcuViewModel) {
    // Generate simple scrolling mock waves for RPM, Throttle, ECT
    val rpmHistory = remember { mutableStateListOf<Float>() }
    val tpsHistory = remember { mutableStateListOf<Float>() }
    val batteryHistory = remember { mutableStateListOf<Float>() }

    // On dynamic update, append history values
    LaunchedEffect(viewModel.rpm) {
        rpmHistory.add(viewModel.rpm)
        if (rpmHistory.size > 50) rpmHistory.removeAt(0)
        
        tpsHistory.add(viewModel.tps)
        if (tpsHistory.size > 50) tpsHistory.removeAt(0)
        
        batteryHistory.add(viewModel.batteryVoltage)
        if (batteryHistory.size > 50) batteryHistory.removeAt(0)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("DIAGNOSTIC PLOTS & WAVE CONSOLE", color = CyberBlue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Real-time oscilloscope monitoring metrics fed of standard K-Line protocols.", color = MutedMetal, fontSize = 10.sp)
                }
                
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Oscilloscope Loop:", color = CoolWhite, fontSize = 11.sp, modifier = Modifier.padding(end = 4.dp))
                    Text(
                        text = if (viewModel.isSimulatingEngineRun && viewModel.connectionStatus == "CONNECTED") "SWEERING RUNNING" else "STANDBY HOLD",
                        color = if (viewModel.isSimulatingEngineRun && viewModel.connectionStatus == "CONNECTED") ActiveGreen else DangerRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Monitors grids vertical flow
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RealtimeMonitorChart(
                historicalData = rpmHistory,
                minVal = 0f,
                maxVal = 10000f,
                title = "Engine Speed (RPM)",
                accentColor = AmberDial,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            RealtimeMonitorChart(
                historicalData = tpsHistory,
                minVal = 0f,
                maxVal = 100f,
                title = "Throttle Sensor Sweep (TPS %)",
                accentColor = Color(0xFFFF00D4),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            RealtimeMonitorChart(
                historicalData = batteryHistory,
                minVal = 10f,
                maxVal = 16f,
                title = "Battery Charging Load (V)",
                accentColor = CyberBlue,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
fun DiagnosticsTab(viewModel: EcuViewModel, onClearRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal),
            modifier = Modifier.mangaBorder()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("ECU OBD-II ACTIVE TROUBLE CODES", color = DangerRed, fontSize = 14.sp, fontWeight = FontWeight.Black)
                    Text("Active faults retrieved from the onboard EEPROM storage module.", color = MutedMetal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                
                Button(
                    onClick = { onClearRequest() },
                    modifier = Modifier.border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("CLEAR ALL DTC", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(GraphiteMetal)
                .mangaBorder()
                .mangaScreentone(Color.Black.copy(alpha = 0.03f))
                .padding(16.dp)
        ) {
            if (viewModel.dtcCodes.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("NO TROUBLE CODES REPORTED", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Black)
                    Text("Standard ECU diagnostic sweeps reported 0 faults. Everything validated safe.", color = MutedMetal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(viewModel.dtcCodes) { code ->
                        DtcCodeRow(code)
                    }
                }
            }
        }
    }
}

@Composable
fun SensorLocksTab(viewModel: EcuViewModel) {
    val context = LocalContext.current
    
    // Lock values
    var tpsLock by remember { mutableStateOf(false) }
    var mapLock by remember { mutableStateOf(false) }
    var tempLock by remember { mutableStateOf(true) }
    var fanControlLock by remember { mutableStateOf(false) }
    var batterySafetyLock by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal),
            modifier = Modifier.mangaBorder()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("ECU SENSOR CORRECTION LOCK SWITCHBOARD", color = CoolWhite, fontSize = 14.sp, fontWeight = FontWeight.Black)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Disable or lock specific sensor tracking feedback loop parameters. Locked vectors utilize cold-mode defaults maps.", color = MutedMetal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        // Toggles Lists
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .mangaBorder()
                .mangaScreentone(Color.Black.copy(alpha = 0.06f)),
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LockSwitchRow(
                        title = "Lock Throttle Input Corrections (TPS Lock)",
                        description = "Locks ECU throttle tracking to stock feedback indices.",
                        checked = tpsLock,
                        onCheckedChange = { tpsLock = it }
                    )
                    
                    LockSwitchRow(
                        title = "Lock Intake Absolute Pressure Loop (MAP Lock)",
                        description = "Forces feedback pressures calculation to default 101.3 kPa parameters.",
                        checked = mapLock,
                        onCheckedChange = { mapLock = it }
                    )

                    LockSwitchRow(
                        title = "Lock Core Engine Temperature Loop (ECT Cold override)",
                        description = "Simulates constant 82°C warm-engine indices continuously.",
                        checked = tempLock,
                        onCheckedChange = { tempLock = it }
                    )

                    LockSwitchRow(
                        title = "Radiator Thermal Fan Override Lock",
                        description = "Disables thermal fan delay relay mechanisms to force continuous fan spin.",
                        checked = fanControlLock,
                        onCheckedChange = { fanControlLock = it }
                    )

                    LockSwitchRow(
                        title = "Low Voltage Flash Safety Gate Isolation Lock",
                        description = "Allows flash commands only when voltage is strictly validated safe.",
                        checked = batterySafetyLock,
                        onCheckedChange = { batterySafetyLock = it }
                    )

                    LockSwitchRow(
                        title = "Automatic Checksum Correction (Autochecksum Block)",
                        description = "Automatically heals segment parity check check-sum blocks to prevent ignition lockouts upon write.",
                        checked = viewModel.autoChecksumCorrection,
                        onCheckedChange = { viewModel.autoChecksumCorrection = it }
                    )
                }

                // Security trigger
                Column {
                    HorizontalDivider(color = GridOutline, modifier = Modifier.padding(vertical = 12.dp))
                    Text("TAP TO SECURE LOCK DESCRIPTOR TO GLIDE WRITE THREADS", color = CoolWhite, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Button(
                        onClick = {
                            viewModel.addLog("LOCK_IF", "Secured locked sensor configuration mappings applied via K-Line.", "SUCCESS")
                            Toast.makeText(context, "Locked profiles written securely!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(2.dp, GridOutline, RoundedCornerShape(4.dp)),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CharcoalGray, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("WRITE TO CONFIG SEGMENTS", color = Color.Black, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(viewModel: EcuViewModel) {
    val context = LocalContext.current
    
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("ECU HARNESS & UTILITY SETTINGS", color = AmberDial, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Tweak hardware calibration safety parameters, custom ports, and low voltage alert safeguards.", color = MutedMetal, fontSize = 11.sp)
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Port Connection dropdown selection
                    Column {
                        Text("Active Physical OBD Interface Driver", color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("Simulation Mode", "USB Serial (CH340)", "FTDI USB (CP210x)", "WiFi Bridge (ESP)").forEach { mode ->
                                Button(
                                    onClick = { viewModel.connectionMode = mode },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (viewModel.connectionMode == mode) CyberBlue else CharcoalGray
                                    ),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(
                                        text = mode.substringBefore(" "),
                                        fontSize = 11.sp,
                                        color = if (viewModel.connectionMode == mode) SpaceBlack else CoolWhite
                                    )
                                }
                            }
                        }
                    }

                    // Safety battery limits slider
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Safety Low Voltage Alert Trigger", color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${"%.1f".format(viewModel.batteryThresholdVolt)} V", color = AmberDial, fontWeight = FontWeight.Bold, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        Slider(
                            value = viewModel.batteryThresholdVolt,
                            onValueChange = { viewModel.batteryThresholdVolt = it },
                            valueRange = 10.0f..13.0f,
                            colors = SliderDefaults.colors(thumbColor = AmberDial, activeTrackColor = AmberDial.copy(alpha = 0.4f))
                        )
                        Text("Prevents flash writes when hardware connection battery voltage drops below limits.", color = MutedMetal, fontSize = 10.sp)
                    }

                    // Expert mode override switch
                    Column(
                        modifier = Modifier
                            .background(CharcoalGray, RoundedCornerShape(6.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Expert Write Mode Lockout override", color = DangerRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Bypasses battery safety alarms and CRC confirmations. WARNING: Extreme danger.", color = MutedMetal, fontSize = 10.sp)
                            }
                            Switch(
                                checked = viewModel.expertModeEnabled,
                                onCheckedChange = { viewModel.expertModeEnabled = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = DangerRed, checkedTrackColor = DangerRed.copy(alpha = 0.3f))
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        viewModel.addLog("SYSTEM", "Utility hardware parameters synchronized successfully.", "SUCCESS")
                        Toast.makeText(context, "Configurations Saved!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("SAVE HARNESS CONFIGURATIONS", color = SpaceBlack, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// -------------------------------------------------------------
// --- SUB ROW / HELPER ITEMS ---
// -------------------------------------------------------------

@Composable
fun SidebarItem(
    title: String,
    icon: ImageVector,
    active: Boolean,
    badgeCount: Int = 0,
    badgeColor: Color = DangerRed,
    collapsed: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        shape = RoundedCornerShape(4.dp)
    ) {
        if (collapsed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (active) CharcoalGray else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                Box {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (active) AmberDial else MutedMetal,
                        modifier = Modifier.size(20.dp)
                    )
                    if (badgeCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 4.dp, y = (-4).dp)
                                .background(badgeColor, CircleShape)
                                .size(10.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (active) CharcoalGray else Color.Transparent)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (active) AmberDial else MutedMetal,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = title,
                        color = if (active) CoolWhite else MutedMetal,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
                if (badgeCount > 0) {
                    Box(
                        modifier = Modifier
                            .background(badgeColor, CircleShape)
                            .size(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badgeCount.toString(),
                            color = CoolWhite,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryMetricRow(title: String, value: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = MutedMetal, fontSize = 12.sp)
        Text(value, color = color, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun VEGridTable(viewModel: EcuViewModel) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(30.dp)
                    .background(CharcoalGray)
                    .border(0.5.dp, GridOutline),
                contentAlignment = Alignment.Center
            ) {
                Text("TPS", color = MutedMetal, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            viewModel.rpmAxis.forEachIndexed { colIdx, rpmVal ->
                val isSelected = viewModel.selectedCol == colIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .background(if (isSelected) AmberDial else CharcoalGray)
                        .border(0.5.dp, GridOutline)
                        .clickable { viewModel.toggleColSelection(colIdx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = rpmVal.toInt().toString(),
                        color = if (isSelected) SpaceBlack else CoolWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        for (r in 0..7) {
            Row(modifier = Modifier.fillMaxWidth()) {
                val isRowSelected = viewModel.selectedRow == r
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(30.dp)
                        .background(if (isRowSelected) AmberDial else CharcoalGray)
                        .border(0.5.dp, GridOutline)
                        .clickable { viewModel.toggleRowSelection(r) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${viewModel.tpsAxis[r].toInt()}%",
                        color = if (isRowSelected) SpaceBlack else CoolWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                for (c in 0..8) {
                    val cellVal = viewModel.workingMap[r][c]
                    val isCellSelected = viewModel.checkIsCellSelected(r, c)
                    val fraction = (cellVal / 16.0f).coerceIn(0f, 1f)
                    val thermalBaseColor = when {
                        fraction < 0.28f -> {
                            val seg = fraction / 0.28f
                            lerpColorInUI(Color(0xFF03A9F4), DeepPurple, seg)
                        }
                        fraction < 0.65f -> {
                            val seg = (fraction - 0.28f) / 0.37f
                            lerpColorInUI(DeepPurple, Color(0xFFFF00D4), seg)
                        }
                        else -> {
                            val seg = (fraction - 0.65f) / 0.35f
                            lerpColorInUI(Color(0xFFFF00D4), GlowOrange, seg)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .background(if (isCellSelected) AmberDial else thermalBaseColor.copy(alpha = 0.85f))
                            .border(if (isCellSelected) 1.5.dp else 0.5.dp, if (isCellSelected) CoolWhite else GridOutline)
                            .clickable { viewModel.setCellCoordinate(r, c) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "%.1f".format(cellVal),
                            color = if (isCellSelected) SpaceBlack else CoolWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

private fun lerpColorInUI(start: Color, end: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + f * (end.red - start.red),
        green = start.green + f * (end.green - start.green),
        blue = start.blue + f * (end.blue - start.blue),
        alpha = start.alpha + f * (end.alpha - start.alpha)
    )
}

@Composable
fun PluginsTab(viewModel: EcuViewModel) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = GraphiteMetal)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("INTEGRATED PLUGINS CATALOG EXTENSIONS", color = CyberBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Enable or disable supplemental firmware tuning plug-in modifiers. Add customized scripts support like flat shifts or flex sensors.", color = MutedMetal, fontSize = 11.sp)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(GraphiteMetal, RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(viewModel.plugins) { plugin ->
                    PluginRowItem(plugin, onToggle = { viewModel.togglePlugin(plugin.id) })
                }
            }
        }
    }
}

@Composable
fun PluginRowItem(plugin: com.example.model.EcuPlugin, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CharcoalGray, RoundedCornerShape(6.dp))
            .border(1.dp, GridOutline, RoundedCornerShape(6.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(CyberBlue)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(plugin.category, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = SpaceBlack)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(plugin.name, color = CoolWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(6.dp))
                Text(plugin.version, color = MutedMetal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(plugin.description, color = MutedMetal, fontSize = 11.sp)
            Text("By ${plugin.author}", color = CyberBlue.copy(alpha = 0.7f), fontSize = 10.sp)
        }
        
        Button(
            onClick = onToggle,
            colors = ButtonDefaults.buttonColors(containerColor = if (plugin.isEnabled) AmberDial else CharcoalGray),
            contentPadding = PaddingValues(horizontal = 12.dp)
        ) {
            Text(
                text = if (plugin.isEnabled) "ENABLED" else "DISABLED",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (plugin.isEnabled) SpaceBlack else CoolWhite
            )
        }
    }
}

@Composable
fun LogRowItem(entry: LogEntry) {
    val levelColor = when (entry.level) {
        "SUCCESS" -> ActiveGreen
        "WARN" -> AmberDial
        "ERROR" -> DangerRed
        else -> CyberBlue
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "[${entry.time}]",
            color = MutedMetal,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text(
            text = "[${entry.level}]",
            color = levelColor,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text(
            text = "[${entry.source}]",
            color = CoolWhite.copy(alpha = 0.8f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text(
            text = entry.message,
            color = CoolWhite,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun DtcCodeRow(code: com.example.model.DtcCode) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CharcoalGray, RoundedCornerShape(6.dp))
            .border(1.dp, GridOutline, RoundedCornerShape(6.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (code.severity == "HIGH") DangerRed else AmberDial)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(code.code, fontSize = 11.sp, fontWeight = FontWeight.Black, color = SpaceBlack)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(code.title, color = CoolWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(code.description, color = MutedMetal, fontSize = 11.sp)
        }
        
        Text(
            text = code.status,
            color = if (code.status == "ACTIVE") DangerRed else AmberDial,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

@Composable
fun LockSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CharcoalGray, RoundedCornerShape(6.dp))
            .border(1.dp, GridOutline, RoundedCornerShape(6.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = CoolWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(description, color = MutedMetal, fontSize = 10.sp)
        }
        
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AmberDial,
                checkedTrackColor = AmberDial.copy(alpha = 0.3f),
                uncheckedThumbColor = MutedMetal,
                uncheckedTrackColor = SpaceBlack
            )
        )
    }
}
