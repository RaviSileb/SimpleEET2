package com.simpleeet2.app.data

import com.simpleeet2.app.model.*
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

class TrzbaRepository(private val db: AppDatabase) {

    val allTrzbyFlow: Flow<List<Trzba>> = db.trzbaDao().getAllTrzbyFlow()

    suspend fun getAllTrzby(): List<Trzba> = db.trzbaDao().getAllTrzby()

    suspend fun getTrzbaById(id: String): Trzba? = db.trzbaDao().getTrzbaById(id)

    suspend fun getTrzbaComplete(id: String): TrzbaComplete? {
        val trzba = db.trzbaDao().getTrzbaById(id) ?: return null
        val dphList = db.dphBreakdownDao().getByTrzbaId(id)
        val eetResp = db.eetResponseDao().getByTrzbaId(id)
        val sourceDoc = db.sourceDocDao().getByTrzbaId(id)
        return TrzbaComplete(trzba, dphList, eetResp, sourceDoc)
    }

    suspend fun saveTrzbaComplete(
        trzba: Trzba,
        dphList: List<DphBreakdown>,
        eetResponse: EetResponse? = null,
        sourceDoc: SourceDoc? = null
    ) {
        db.trzbaDao().insertTrzba(trzba)
        if (dphList.isNotEmpty()) {
            db.dphBreakdownDao().deleteByTrzbaId(trzba.id)
            db.dphBreakdownDao().insertAll(dphList)
        }
        if (eetResponse != null) {
            db.eetResponseDao().insert(eetResponse)
        }
        if (sourceDoc != null) {
            db.sourceDocDao().insert(sourceDoc)
        }
    }

    suspend fun updateTrzbaStatus(id: String, status: EetStatus) {
        val trzba = db.trzbaDao().getTrzbaById(id)
        if (trzba != null) {
            db.trzbaDao().updateTrzba(trzba.copy(stavEet = status))
        }
    }

    suspend fun updateEetResponse(response: EetResponse) {
        db.eetResponseDao().insert(response)
    }

    suspend fun findDuplicateTriplet(dic: String, cisloDokladu: String, celkTrzba: Double): Trzba? {
        return db.trzbaDao().findDuplicateTriplet(dic, cisloDokladu, celkTrzba)
    }

    suspend fun findDuplicateFileHash(hashSha256: String): SourceDoc? {
        return db.sourceDocDao().findByHash(hashSha256)
    }

    suspend fun getOfflineTrzby(): List<Trzba> {
        return db.trzbaDao().getTrzbyByStatus(EetStatus.OFFLINE_PKP)
    }

    companion object {
        fun calculateSha256(content: ByteArray): String {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(content)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
