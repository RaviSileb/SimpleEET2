package com.simpleeet2.app.ui

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simpleeet2.app.model.ConfidenceLevel
import com.simpleeet2.app.model.EetStatus
import com.simpleeet2.app.ui.theme.*
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(viewModel: MainViewModel) {
    val currentTab by viewModel.currentTab.collectAsState()
    val isDeXMode by viewModel.isDeXMode.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("sEET2", fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.width(8.dp))
                        Badge(containerColor = if (isDeXMode) SamsungDeXBlue else MaterialTheme.colorScheme.primary) {
                            Text(if (isDeXMode) "Samsung DeX" else "S23 Ultra NPU", color = Color.White)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.setDeXMode(!isDeXMode) }) {
                        Icon(
                            imageVector = if (isDeXMode) Icons.Default.DesktopWindows else Icons.Default.PhoneAndroid,
                            contentDescription = "Toggle DeX Mode"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == AppTab.SCANNER,
                    onClick = { viewModel.setTab(AppTab.SCANNER) },
                    icon = { Icon(Icons.Default.CameraAlt, "Skener") },
                    label = { Text("Skener") }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.DEX_BATCH,
                    onClick = { viewModel.setTab(AppTab.DEX_BATCH) },
                    icon = { Icon(Icons.Default.ViewList, "Hromadný import") },
                    label = { Text("Hromadný (DeX)") }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.ARCHIVE,
                    onClick = { viewModel.setTab(AppTab.ARCHIVE) },
                    icon = { Icon(Icons.Default.ReceiptLong, "Archiv & Export") },
                    label = { Text("Archiv") }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.SETTINGS,
                    onClick = { viewModel.setTab(AppTab.SETTINGS) },
                    icon = { Icon(Icons.Default.Security, "Knox & Nastavení") },
                    label = { Text("Nastavení") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (currentTab) {
                AppTab.SCANNER -> ZeroFrictionScannerScreen(viewModel)
                AppTab.DEX_BATCH -> DeXBatchScreen(viewModel)
                AppTab.ARCHIVE -> ArchiveExportScreen(viewModel)
                AppTab.SETTINGS -> SettingsScreen(viewModel)
            }
        }
    }
}

@Composable
fun ZeroFrictionScannerScreen(viewModel: MainViewModel) {
    val state by viewModel.receiptState.collectAsState()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Camera / NPU Viewfinder Simulator Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Black),
            shape = RoundedCornerShape(12.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = Color.LightGray, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Samsung S23 Ultra NPU CameraX", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Auto-Capture & AR Binarizace aktivní", color = Color.Gray, fontSize = 12.sp)
                }

                // S-Pen Air Button Floating Action
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val mockText = """
                                POTVRZENÍ O NÁKUPU
                                DIČ: CZ12345679
                                ÚČTENKA: DOC-2026-9901
                                DPH 21%: Základ 1033.06 Kč, Daň 216.94 Kč
                                CELKEM: 1250.00 CZK
                                Děkujeme za návštěvu!
                            """.trimIndent()
                            viewModel.processReceiptOcr(mockText, isDamaged = false)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Skenovat (Air Button)")
                    }

                    OutlinedButton(
                        onClick = {
                            val damagedText = """
                                P...VRZ... O NAK...
                                DIČ: CZ99999999 (nečitelné)
                                UCTENKA: ???-2026
                                CELKEM: 850.50
                            """.trimIndent()
                            viewModel.processReceiptOcr(damagedText, isDamaged = true)
                        }
                    ) {
                        Text("Zmačkaná (<75%)")
                    }
                }
            }
        }

        // 2. Confidence Indicator Banner (Green / Yellow / Red)
        val (bannerBg, bannerFg, bannerText) = when (state.confidenceLevel) {
            ConfidenceLevel.HIGH -> Triple(GreenLight, GreenHighConfidence, "Vysoká jistota (> 95 %) — Automatické schválení za ${state.countdownSeconds}s")
            ConfidenceLevel.MEDIUM -> Triple(YellowLight, YellowMediumConfidence, "Střední jistota (75–95 %) — Zkontrolujte předvyplněná data")
            ConfidenceLevel.LOW -> Triple(RedLight, RedLowConfidence, "Nízká jistota (< 75 %) — Pozastaveno, vyžaduje manuální / S-Pen korekci")
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = bannerBg),
            border = BorderStroke(1.dp, bannerFg)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when (state.confidenceLevel) {
                        ConfidenceLevel.HIGH -> Icons.Default.CheckCircle
                        ConfidenceLevel.MEDIUM -> Icons.Default.Warning
                        ConfidenceLevel.LOW -> Icons.Default.Error
                    },
                    contentDescription = null,
                    tint = bannerFg
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(bannerText, color = bannerFg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("Celkové skóre OCR: ${(state.overallConfidence * 100).toInt()} %", color = bannerFg, fontSize = 11.sp)
                }

                if (state.isCountingDown) {
                    Button(
                        onClick = { viewModel.cancelCountdown() },
                        colors = ButtonDefaults.buttonColors(containerColor = RedLowConfidence)
                    ) {
                        Text("Storno", fontSize = 12.sp)
                    }
                }
            }
        }

        // 3. Extracted Fields Form (Zero-Friction UI)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Extrahovaná data z dokladu", fontWeight = FontWeight.Bold)

                OutlinedTextField(
                    value = state.dic,
                    onValueChange = { viewModel.updateReceiptField(dic = it) },
                    label = { Text("DIČ poplatníka") },
                    modifier = Modifier.fillMaxWidth(),
                    isError = state.confidenceLevel == ConfidenceLevel.LOW,
                    leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) }
                )

                OutlinedTextField(
                    value = state.amount,
                    onValueChange = { viewModel.updateReceiptField(amount = it) },
                    label = { Text("Celková částka (CZK)") },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.AttachMoney, contentDescription = null) }
                )

                OutlinedTextField(
                    value = state.docNum,
                    onValueChange = { viewModel.updateReceiptField(docNum = it) },
                    label = { Text("Číslo dokladu") },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.Receipt, contentDescription = null) }
                )

                // S-Pen Hover View Zoom Preview Simulation
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "S-Pen Air View (Lupa): ${if (state.isHoveringMagnifier) "Aktivní" else "Připraven"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                    TextButton(onClick = { viewModel.setHoveringMagnifier(!state.isHoveringMagnifier) }) {
                        Text("Test Lupy")
                    }
                }

                if (state.isHoveringMagnifier) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("🔍 S-Pen Air View Výřez originálu:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(state.rawOcrText ?: "Žádný náhled dokladu", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = { viewModel.submitCurrentReceipt() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSubmitting
                ) {
                    if (state.isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Podepisování v Knox TEE & Odesílání...")
                    } else {
                        Text("Odeslat na EET 2.0 (Podpis v Knox Vault)")
                    }
                }

                if (state.lastResult != null) {
                    Text(
                        state.lastResult ?: "",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
fun DeXBatchScreen(viewModel: MainViewModel) {
    val summary by viewModel.batchSummary.collectAsState()
    val context = LocalContext.current
    var isSubmittingAll by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // DeX Top Info Banner
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SamsungDeXSurface)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Samsung DeX — Hromadný import & dispečink", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Klávesové zkratky: Ctrl+I (Import), Ctrl+Enter (Odeslat platné)", color = Color.LightGray, fontSize = 12.sp)
                }

                Button(
                    onClick = { viewModel.loadMockBatch(100, 5) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Načíst XLSX (100 dokladů)")
                }
            }
        }

        if (summary != null) {
            val sum = summary!!
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Celkem", fontSize = 11.sp)
                        Text("${sum.totalCount}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = GreenLight)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Platné", fontSize = 11.sp, color = GreenHighConfidence)
                        Text("${sum.validCount}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GreenHighConfidence)
                    }
                }
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = RedLight)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Chyby validace", fontSize = 11.sp, color = RedLowConfidence)
                        Text("${sum.invalidCount}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = RedLowConfidence)
                    }
                }
            }

            // 1-Click Action Button
            Button(
                onClick = {
                    isSubmittingAll = true
                    viewModel.submitAllValidBatchItems { count ->
                        isSubmittingAll = false
                        Toast.makeText(context, "Odesláno $count platných dokladů!", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSubmittingAll && sum.validCount > 0,
                colors = ButtonDefaults.buttonColors(containerColor = GreenHighConfidence)
            ) {
                if (isSubmittingAll) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Hromadné podepisování a odesílání...")
                } else {
                    Text("1-Click: Odeslat všechny platné (${sum.validCount})")
                }
            }

            // Table of items
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sum.items) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        border = if (!item.isValid) BorderStroke(1.dp, RedLowConfidence) else null
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.trzba.cisloDokladu, fontWeight = FontWeight.Bold)
                                Text("DIČ: ${item.trzba.dicPoplatnik}", fontSize = 12.sp)
                                if (!item.isValid) {
                                    Text(item.validationErrors.joinToString(), color = RedLowConfidence, fontSize = 11.sp)
                                }
                            }
                            Text("${item.trzba.celkTrzba} CZK", fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = if (item.isValid) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = if (item.isValid) GreenHighConfidence else RedLowConfidence
                            )
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Žádný dávkový soubor není načten. Přetáhněte soubor nebo klikněte na 'Načíst XLSX'.", color = Color.Gray)
            }
        }
    }
}

@Composable
fun ArchiveExportScreen(viewModel: MainViewModel) {
    val trzby by viewModel.allTrzby.collectAsState()
    val context = LocalContext.current
    var exportStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Export pro účetní systémy", fontWeight = FontWeight.Bold)
                Text("Generuje ZIP archiv: Pohoda XML, Money S3 CSV, Abra JSON-LD a FIK QR kódy", fontSize = 12.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = {
                    val targetDir = context.cacheDir
                    val zipFile = viewModel.exportAccountingPackage(targetDir)
                    exportStatus = "Balíček vygenerován: ${zipFile.name} (${zipFile.length()} bajtů)"
                    Toast.makeText(context, exportStatus, Toast.LENGTH_LONG).show()
                }) {
                    Icon(Icons.Default.Archive, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Vygenerovat Pohoda ZIP export")
                }

                if (exportStatus != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(exportStatus!!, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }

        Text("Evidované tržby v zařízení (${trzby.size})", fontWeight = FontWeight.Bold)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(trzby) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.cisloDokladu, fontWeight = FontWeight.Bold)
                            Text("DIČ: ${item.dicPoplatnik} | ${item.datTrzby}", fontSize = 11.sp, color = Color.Gray)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${item.celkTrzba} CZK", fontWeight = FontWeight.Bold)
                            Badge(
                                containerColor = when (item.stavEet) {
                                    EetStatus.SENT_FIK -> GreenHighConfidence
                                    EetStatus.OFFLINE_PKP -> YellowMediumConfidence
                                    else -> RedLowConfidence
                                }
                            ) {
                                Text(item.stavEet.name, color = Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val knoxVault = viewModel.knoxVaultManager
    var simulateTimeout by remember { mutableStateOf(false) }
    var simulate503 by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Samsung Knox Vault TEE", fontWeight = FontWeight.Bold)
                Text("Hardwarově izolované úložiště certifikátu poplatníka (EAL6+)", fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = GreenHighConfidence)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Knox Vault TEE Aktivní & Privátní klíč chráněn", color = GreenHighConfidence, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Termux & REST Micro-Daemon", fontWeight = FontWeight.Bold)
                Text("Lokální API pro skriptování a integraci na 127.0.0.1:8080", fontSize = 12.sp)
                Text("Podporované endpointy: /status, /submit, /batch, /trzby", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("QA Simulace výpadků EET 2.0", fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Simulovat Timeout > 2000 ms")
                    Switch(
                        checked = simulateTimeout,
                        onCheckedChange = {
                            simulateTimeout = it
                            viewModel.eetClient.simulateServerDelayMs = if (it) 2500L else 0L
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Simulovat Chybu 503 (Offline PKP fallback)")
                    Switch(
                        checked = simulate503,
                        onCheckedChange = {
                            simulate503 = it
                            viewModel.eetClient.simulateServerFailure = it
                        }
                    )
                }
            }
        }
    }
}
