package com.simpleeet2.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

enum class EetStatus {
    DRAFT,
    PENDING,
    SENT_FIK,
    OFFLINE_PKP,
    ERROR,
    VALIDATION_ERROR
}

enum class ConfidenceLevel {
    HIGH,   // > 95% - Green (3s auto-send countdown)
    MEDIUM, // 75-95% - Yellow (Prefilled, visual highlight)
    LOW     // < 75% - Red (Paused, focus on error field, S-Pen magnifier)
}

@Entity(tableName = "tb_trzba")
data class Trzba(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val dicPoplatnik: String,
    val idProvoz: String = "11",
    val idPokl: String = "POKL-01",
    val poradCis: String,
    val datTrzby: String, // ISO-8601
    val celkTrzba: Double,
    val stavEet: EetStatus = EetStatus.PENDING,
    val cisloDokladu: String = poradCis,
    val rezim: Int = 0 // 0 = standard, 1 = zjednoduseny
)

@Entity(tableName = "tb_dph_breakdown")
data class DphBreakdown(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val trzbaId: String,
    val sazbaDph: Double, // 21.0, 12.0, 0.0
    val zaklad: Double,
    val dan: Double
)

@Entity(tableName = "tb_eet_response")
data class EetResponse(
    @PrimaryKey
    val trzbaId: String,
    val fik: String? = null,
    val bkp: String,
    val pkp: String,
    val eetTimestamp: String,
    val rawXml: String? = null,
    val isOfflineFallback: Boolean = false,
    val errorMessage: String? = null
)

@Entity(tableName = "tb_source_doc")
data class SourceDoc(
    @PrimaryKey
    val trzbaId: String,
    val hashSha256: String,
    val filename: String,
    val confidenceScore: Float, // 0.0 - 1.0
    val ocrRawText: String? = null,
    val imagePath: String? = null
)

data class TrzbaComplete(
    val trzba: Trzba,
    val dphList: List<DphBreakdown> = emptyList(),
    val eetResponse: EetResponse? = null,
    val sourceDoc: SourceDoc? = null
)
