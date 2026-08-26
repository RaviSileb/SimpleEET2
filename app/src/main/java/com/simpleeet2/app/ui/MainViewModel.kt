package com.simpleeet2.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.simpleeet2.app.crypto.KnoxVaultManager
import com.simpleeet2.app.data.AppDatabase
import com.simpleeet2.app.data.TrzbaRepository
import com.simpleeet2.app.eet.EetGatewayClient
import com.simpleeet2.app.eet.EetSendResult
import com.simpleeet2.app.eet.OfflineQueueManager
import com.simpleeet2.app.exporter.AccountingExportService
import com.simpleeet2.app.importer.BatchImportSummary
import com.simpleeet2.app.importer.InvoiceBatchImporter
import com.simpleeet2.app.model.*
import com.simpleeet2.app.ocr.NpuOcrEngine
import com.simpleeet2.app.ocr.OcrExtractionResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

enum class AppTab {
    SCANNER,
    DEX_BATCH,
    ARCHIVE,
    SETTINGS
}

data class CurrentReceiptState(
    val dic: String = "CZ12345679",
    val amount: String = "1250.00",
    val docNum: String = "POKL-2026-001",
    val date: String = "",
    val dphList: List<DphBreakdown> = emptyList(),
    val confidenceLevel: ConfidenceLevel = ConfidenceLevel.HIGH,
    val overallConfidence: Float = 0.98f,
    val isCountingDown: Boolean = false,
    val countdownSeconds: Int = 3,
    val isSubmitting: Boolean = false,
    val lastResult: String? = null,
    val isHoveringMagnifier: Boolean = false,
    val hoveredField: String? = null,
    val rawOcrText: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    val repository = TrzbaRepository(db)
    val knoxVaultManager = KnoxVaultManager.getInstance()
    val eetClient = EetGatewayClient(knoxVaultManager)
    val offlineQueueManager = OfflineQueueManager(repository, eetClient)
    val ocrEngine = NpuOcrEngine()
    val batchImporter = InvoiceBatchImporter()
    val exportService = AccountingExportService()

    private val _currentTab = MutableStateFlow(AppTab.SCANNER)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _receiptState = MutableStateFlow(CurrentReceiptState())
    val receiptState: StateFlow<CurrentReceiptState> = _receiptState.asStateFlow()

    private val _batchSummary = MutableStateFlow<BatchImportSummary?>(null)
    val batchSummary: StateFlow<BatchImportSummary?> = _batchSummary.asStateFlow()

    private val _isDeXMode = MutableStateFlow(false)
    val isDeXMode: StateFlow<Boolean> = _isDeXMode.asStateFlow()

    val allTrzby: StateFlow<List<Trzba>> = repository.allTrzbyFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    private var countdownJob: Job? = null

    init {
        val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())
        _receiptState.update { it.copy(date = nowIso) }
    }

    fun setTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun setDeXMode(enabled: Boolean) {
        _isDeXMode.value = enabled
    }

    fun processReceiptOcr(sampleText: String, isDamaged: Boolean = false) {
        countdownJob?.cancel()
        val ocrRes = ocrEngine.processReceiptText(sampleText, isCrumpledOrDamaged = isDamaged)

        val dicVal = ocrRes.dic?.value ?: "CZ12345679"
        val amountVal = ocrRes.celkTrzba?.value?.toString() ?: "0.00"
        val docNumVal = ocrRes.cisloDokladu?.value ?: ("FAK-" + UUID.randomUUID().toString().substring(0, 6).uppercase())
        val dateVal = ocrRes.datTrzby?.value ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

        _receiptState.value = CurrentReceiptState(
            dic = dicVal,
            amount = amountVal,
            docNum = docNumVal,
            date = dateVal,
            dphList = ocrRes.dphList,
            confidenceLevel = ocrRes.confidenceLevel,
            overallConfidence = ocrRes.overallConfidence,
            rawOcrText = sampleText,
            isCountingDown = ocrRes.confidenceLevel == ConfidenceLevel.HIGH,
            countdownSeconds = 3
        )

        // Zero-Friction: If High confidence (>95%), start 3s auto-send countdown
        if (ocrRes.confidenceLevel == ConfidenceLevel.HIGH) {
            startCountdown()
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (sec in 3 downTo 1) {
                _receiptState.update { it.copy(countdownSeconds = sec, isCountingDown = true) }
                delay(1000)
            }
            _receiptState.update { it.copy(isCountingDown = false) }
            submitCurrentReceipt()
        }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        _receiptState.update { it.copy(isCountingDown = false) }
    }

    fun updateReceiptField(dic: String? = null, amount: String? = null, docNum: String? = null) {
        _receiptState.update { current ->
            current.copy(
                dic = dic ?: current.dic,
                amount = amount ?: current.amount,
                docNum = docNum ?: current.docNum
            )
        }
    }

    fun setHoveringMagnifier(isHovering: Boolean, fieldName: String? = null) {
        _receiptState.update { it.copy(isHoveringMagnifier = isHovering, hoveredField = fieldName) }
    }

    fun submitCurrentReceipt() {
        countdownJob?.cancel()
        val current = _receiptState.value
        val amountNum = current.amount.toDoubleOrNull() ?: 0.0

        viewModelScope.launch {
            _receiptState.update { it.copy(isSubmitting = true) }

            val trzba = Trzba(
                dicPoplatnik = current.dic,
                poradCis = current.docNum,
                datTrzby = current.date,
                celkTrzba = amountNum,
                stavEet = EetStatus.PENDING,
                cisloDokladu = current.docNum
            )

            val dph = current.dphList.ifEmpty {
                val base21 = Math.round((amountNum / 1.21) * 100.0) / 100.0
                val tax21 = Math.round((amountNum - base21) * 100.0) / 100.0
                listOf(DphBreakdown(trzbaId = trzba.id, sazbaDph = 21.0, zaklad = base21, dan = tax21))
            }

            val result = eetClient.sendTrzba(trzba)
            when (result) {
                is EetSendResult.Success -> {
                    repository.saveTrzbaComplete(
                        trzba.copy(stavEet = EetStatus.SENT_FIK),
                        dph,
                        result.response,
                        SourceDoc(trzba.id, "hash_" + UUID.randomUUID(), "receipt.jpg", current.overallConfidence, current.rawOcrText)
                    )
                    _receiptState.update {
                        it.copy(
                            isSubmitting = false,
                            lastResult = "Odesláno online! FIK: ${result.response.fik?.substring(0, 16)}..."
                        )
                    }
                }
                is EetSendResult.OfflineSaved -> {
                    repository.saveTrzbaComplete(
                        trzba.copy(stavEet = EetStatus.OFFLINE_PKP),
                        dph,
                        result.response,
                        SourceDoc(trzba.id, "hash_" + UUID.randomUUID(), "receipt.jpg", current.overallConfidence, current.rawOcrText)
                    )
                    offlineQueueManager.enqueueOfflineTrzba(trzba, result.response)
                    _receiptState.update {
                        it.copy(
                            isSubmitting = false,
                            lastResult = "Uloženo offline s PKP! BKP: ${result.response.bkp.substring(0, 17)}..."
                        )
                    }
                }
                is EetSendResult.Error -> {
                    _receiptState.update {
                        it.copy(
                            isSubmitting = false,
                            lastResult = "Chyba: ${result.message}"
                        )
                    }
                }
            }
        }
    }

    fun loadMockBatch(totalRows: Int = 100, invalidRows: Int = 5) {
        val mockData = batchImporter.generateMockBatchData(totalRows, invalidRows)
        val summary = batchImporter.parseInvoiceData(mockData.byteInputStream(), "faktury_import.xlsx")
        _batchSummary.value = summary
    }

    fun submitAllValidBatchItems(onComplete: (Int) -> Unit) {
        val summary = _batchSummary.value ?: return
        viewModelScope.launch {
            var sent = 0
            for (item in summary.items) {
                if (item.isValid) {
                    val res = eetClient.sendTrzba(item.trzba)
                    if (res is EetSendResult.Success) {
                        repository.saveTrzbaComplete(item.trzba.copy(stavEet = EetStatus.SENT_FIK), item.dphList, res.response)
                    } else if (res is EetSendResult.OfflineSaved) {
                        repository.saveTrzbaComplete(item.trzba.copy(stavEet = EetStatus.OFFLINE_PKP), item.dphList, res.response)
                    }
                    sent++
                }
            }
            onComplete(sent)
        }
    }

    fun exportAccountingPackage(targetDir: File): File {
        val file = File(targetDir, "sEET2_Pohoda_Export_${System.currentTimeMillis()}.zip")
        // Get snapshot of completed items
        val list = runBlocking {
            val all = repository.getAllTrzby()
            all.mapNotNull { repository.getTrzbaComplete(it.id) }
        }
        return exportService.createAccountingExportZip(list, file)
    }
}
