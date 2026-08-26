package com.simpleeet2.app.eet

import com.simpleeet2.app.crypto.KnoxVaultManager
import com.simpleeet2.app.data.TrzbaRepository
import com.simpleeet2.app.model.EetResponse
import com.simpleeet2.app.model.EetStatus
import com.simpleeet2.app.model.Trzba
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

sealed class EetSendResult {
    data class Success(val response: EetResponse) : EetSendResult()
    data class OfflineSaved(val response: EetResponse, val reason: String) : EetSendResult()
    data class Error(val message: String) : EetSendResult()
}

class EetGatewayClient(
    private val knoxVaultManager: KnoxVaultManager = KnoxVaultManager.getInstance(),
    private val timeoutMs: Long = 2000L
) {
    var simulateServerFailure: Boolean = false
    var simulateServerDelayMs: Long = 0L

    /**
     * Dispatches Tržba to EET 2.0 Gateway with strict 2000ms SLA timeout.
     */
    suspend fun sendTrzba(trzba: Trzba): EetSendResult = withContext(Dispatchers.IO) {
        val payload = knoxVaultManager.buildPkpPayload(
            dicPoplatnik = trzba.dicPoplatnik,
            idProvoz = trzba.idProvoz,
            idPokl = trzba.idPokl,
            poradCis = trzba.poradCis,
            datTrzby = trzba.datTrzby,
            celkTrzba = trzba.celkTrzba
        )

        // Generate PKP and BKP in Knox Vault TEE (< 50ms)
        val pkp = knoxVaultManager.generatePkp(payload)
        val bkp = knoxVaultManager.generateBkp(pkp)
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

        try {
            // Enforce hard 2000ms timeout
            withTimeout(timeoutMs) {
                if (simulateServerDelayMs > 0) {
                    delay(simulateServerDelayMs)
                }

                if (simulateServerFailure) {
                    throw RuntimeException("HTTP 503 Service Unavailable (EET 2.0 Maintenance)")
                }

                // Build XML/SOAP WS-Security message
                val xmlMessage = buildEetXml(trzba, pkp, bkp, timestamp)

                // Simulated EET 2.0 Server Response (FIK Generation)
                val fik = "e34a2d81-" + UUID.randomUUID().toString().substring(0, 18) + "-01"
                
                val successResponse = EetResponse(
                    trzbaId = trzba.id,
                    fik = fik,
                    bkp = bkp,
                    pkp = pkp,
                    eetTimestamp = timestamp,
                    rawXml = xmlMessage,
                    isOfflineFallback = false
                )

                EetSendResult.Success(successResponse)
            }
        } catch (e: TimeoutCancellationException) {
            // Fallback to offline with PKP
            val offlineResponse = EetResponse(
                trzbaId = trzba.id,
                fik = null,
                bkp = bkp,
                pkp = pkp,
                eetTimestamp = timestamp,
                rawXml = null,
                isOfflineFallback = true,
                errorMessage = "Hard timeout exceeded (${timeoutMs}ms)"
            )
            EetSendResult.OfflineSaved(offlineResponse, "Timeout 2000ms - Uloženo offline s PKP")
        } catch (e: Exception) {
            // Fallback to offline with PKP on server error 5xx
            val offlineResponse = EetResponse(
                trzbaId = trzba.id,
                fik = null,
                bkp = bkp,
                pkp = pkp,
                eetTimestamp = timestamp,
                rawXml = null,
                isOfflineFallback = true,
                errorMessage = e.message
            )
            EetSendResult.OfflineSaved(offlineResponse, "Chyba serveru (${e.message}) - Uloženo offline s PKP")
        }
    }

    private fun buildEetXml(trzba: Trzba, pkp: String, bkp: String, timestamp: String): String {
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:eet="http://fs.mfcr.cz/eet/schema/v2">
               <soapenv:Header/>
               <soapenv:Body>
                  <eet:Trzba>
                     <eet:Hlavicka uuid_zpravy="${UUID.randomUUID()}" dat_odesl="$timestamp" prvni_zaslani="true"/>
                     <eet:Data dic_popl="${trzba.dicPoplatnik}" id_provoz="${trzba.idProvoz}" id_pokl="${trzba.idPokl}" porad_cis="${trzba.poradCis}" dat_trzby="${trzba.datTrzby}" celk_trzba="${trzba.celkTrzba}" rezim="${trzba.rezim}"/>
                     <eet:KontrolniKody>
                        <eet:pkp digest="SHA256" cipher="RSA2048">$pkp</eet:pkp>
                        <eet:bkp digest="SHA1" format="HEX">$bkp</eet:bkp>
                     </eet:KontrolniKody>
                  </eet:Trzba>
               </soapenv:Body>
            </soapenv:Envelope>
        """.trimIndent()
    }
}
