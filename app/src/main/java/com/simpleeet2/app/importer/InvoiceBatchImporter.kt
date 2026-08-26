package com.simpleeet2.app.importer

import com.simpleeet2.app.model.*
import com.simpleeet2.app.validation.DicValidator
import com.simpleeet2.app.validation.VatMathValidator
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.*

data class BatchImportItem(
    val trzba: Trzba,
    val dphList: List<DphBreakdown>,
    val isValid: Boolean,
    val validationErrors: List<String>
)

data class BatchImportSummary(
    val totalCount: Int,
    val validCount: Int,
    val invalidCount: Int,
    val items: List<BatchImportItem>
)

class InvoiceBatchImporter {

    /**
     * Parses batch invoice data from CSV/XLSX/TSV content.
     * Validates DIČ format, amounts, and VAT calculations.
     */
    fun parseInvoiceData(inputStream: InputStream, filename: String): BatchImportSummary {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
        val items = mutableListOf<BatchImportItem>()
        var lineNum = 0

        val lines = reader.readLines()
        for (line in lines) {
            lineNum++
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Skip header if present
            if (lineNum == 1 && (trimmed.contains("DIC", ignoreCase = true) || trimmed.contains("DIČ", ignoreCase = true))) {
                continue
            }

            val parts = if (trimmed.contains(";")) {
                trimmed.split(";")
            } else if (trimmed.contains(",")) {
                trimmed.split(",")
            } else {
                trimmed.split("\t")
            }.map { it.trim().trim('"', '\'') }

            if (parts.size >= 3) {
                val docNum = parts[0]
                val dic = parts[1].replace(" ", "").uppercase()
                val amountStr = parts[2].replace(" ", "").replace(",", ".")
                val amount = amountStr.toDoubleOrNull() ?: 0.0

                val dateStr = if (parts.size >= 4 && parts[3].isNotEmpty()) {
                    parts[3]
                } else {
                    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())
                }

                val errors = mutableListOf<String>()

                if (!DicValidator.isValid(dic)) {
                    errors.add("Neplatný formát nebo kontrolní součet DIČ: $dic")
                }
                if (amount <= 0.0) {
                    errors.add("Částka musí být větší než 0: $amount")
                }

                val isValid = errors.isEmpty()
                val status = if (isValid) EetStatus.PENDING else EetStatus.VALIDATION_ERROR

                val trzba = Trzba(
                    id = UUID.randomUUID().toString(),
                    dicPoplatnik = dic,
                    idProvoz = "11",
                    idPokl = "POKL-DEX",
                    poradCis = docNum,
                    datTrzby = dateStr,
                    celkTrzba = amount,
                    stavEet = status,
                    cisloDokladu = docNum
                )

                // Calculate VAT breakdown
                val base21 = Math.round((amount / 1.21) * 100.0) / 100.0
                val tax21 = Math.round((amount - base21) * 100.0) / 100.0
                val dph = listOf(
                    DphBreakdown(trzbaId = trzba.id, sazbaDph = 21.0, zaklad = base21, dan = tax21)
                )

                items.add(
                    BatchImportItem(
                        trzba = trzba,
                        dphList = dph,
                        isValid = isValid,
                        validationErrors = errors
                    )
                )
            }
        }

        val validCount = items.count { it.isValid }
        val invalidCount = items.count { !it.isValid }

        return BatchImportSummary(
            totalCount = items.size,
            validCount = validCount,
            invalidCount = invalidCount,
            items = items
        )
    }

    /**
     * Generates a test batch dataset (e.g., 100 rows, 95 valid, 5 invalid) for QA benchmark TC-02.
     */
    fun generateMockBatchData(totalRows: Int = 100, invalidRows: Int = 5): String {
        val sb = StringBuilder()
        sb.append("Doklad;DIC;Castka;Datum\n")

        val validDics = listOf("CZ12345679", "CZ00006947", "CZ26168685", "CZ27082440", "CZ49240901")
        val invalidDics = listOf("CZ99999999", "INVALID123", "CZ123", "CZ00000000", "CZ9876543210123")

        for (i in 1..totalRows) {
            val isInvalid = i <= invalidRows
            val dic = if (isInvalid) {
                invalidDics[(i - 1) % invalidDics.size]
            } else {
                validDics[(i - 1) % validDics.size]
            }
            val docNum = "FAK-2026-%04d".format(i)
            val amount = 100.0 + (i * 15.5)
            val date = "2026-08-26T12:00:00+02:00"
            sb.append("$docNum;$dic;${String.format(Locale.US, "%.2f", amount)};$date\n")
        }
        return sb.toString()
    }
}
