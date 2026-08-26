package com.simpleeet2.app.eet

import com.simpleeet2.app.data.TrzbaRepository
import com.simpleeet2.app.model.EetResponse
import com.simpleeet2.app.model.EetStatus
import com.simpleeet2.app.model.Trzba
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class OfflineQueueManager(
    private val repository: TrzbaRepository,
    private val client: EetGatewayClient = EetGatewayClient()
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val isSyncing = AtomicBoolean(false)

    // Retry counts for exponential backoff: 10s, 30s, 120s, 600s
    private val backoffDelaysSeconds = listOf(10L, 30L, 120L, 600L)
    private val retryAttempts = ConcurrentHashMap<String, Int>()

    suspend fun enqueueOfflineTrzba(trzba: Trzba, initialResponse: EetResponse) {
        repository.updateTrzbaStatus(trzba.id, EetStatus.OFFLINE_PKP)
        repository.updateEetResponse(initialResponse)
        retryAttempts[trzba.id] = 0
    }

    fun triggerAutoSync(onCompletion: ((Int) -> Unit)? = null) {
        if (!isSyncing.compareAndSet(false, true)) return

        scope.launch {
            var syncedCount = 0
            try {
                val offlineItems = repository.getOfflineTrzby()
                for (trzba in offlineItems) {
                    val attempt = retryAttempts[trzba.id] ?: 0
                    val delaySec = backoffDelaysSeconds.getOrElse(attempt) { 600L }

                    val result = client.sendTrzba(trzba)
                    when (result) {
                        is EetSendResult.Success -> {
                            repository.updateTrzbaStatus(trzba.id, EetStatus.SENT_FIK)
                            repository.updateEetResponse(result.response)
                            retryAttempts.remove(trzba.id)
                            syncedCount++
                        }
                        is EetSendResult.OfflineSaved -> {
                            retryAttempts[trzba.id] = (attempt + 1).coerceAtMost(backoffDelaysSeconds.size - 1)
                        }
                        is EetSendResult.Error -> {
                            retryAttempts[trzba.id] = (attempt + 1).coerceAtMost(backoffDelaysSeconds.size - 1)
                        }
                    }
                }
            } finally {
                isSyncing.set(false)
                onCompletion?.invoke(syncedCount)
            }
        }
    }

    fun getRetryAttempt(trzbaId: String): Int = retryAttempts[trzbaId] ?: 0

    fun getNextBackoffDelaySeconds(trzbaId: String): Long {
        val attempt = retryAttempts[trzbaId] ?: 0
        return backoffDelaysSeconds.getOrElse(attempt) { 600L }
    }
}
