package com.simpleeet2.app.exporter

import com.simpleeet2.app.model.TrzbaComplete
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AccountingExportService {

    /**
     * Generates a complete ZIP archive for accounting software (Pohoda, Money S3, Abra).
     */
    fun createAccountingExportZip(trzby: List<TrzbaComplete>, outputFile: File): File {
        val fos = FileOutputStream(outputFile)
        val zos = ZipOutputStream(fos)

        // 1. Stormware Pohoda XML DataPack
        val pohodaXml = generatePohodaXml(trzby)
        zos.putNextEntry(ZipEntry("pohoda_export.xml"))
        zos.write(pohodaXml.toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        // 2. Money S3 CSV Export
        val moneyCsv = generateMoneyS3Csv(trzby)
        zos.putNextEntry(ZipEntry("money_s3_trzny_listek.csv"))
        zos.write(moneyCsv.toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        // 3. JSON-LD Audit Log (Abra Flexi / DevSecOps)
        val jsonLd = generateJsonLdAudit(trzby)
        zos.putNextEntry(ZipEntry("audit_log_eet2.json"))
        zos.write(jsonLd.toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        // 4. Receipt QR Code Specification & Confirmation Report
        val qrReport = generateQrCodeReceiptReport(trzby)
        zos.putNextEntry(ZipEntry("fik_qr_prehled.txt"))
        zos.write(qrReport.toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        zos.finish()
        zos.close()
        fos.close()

        return outputFile
    }

    fun generatePohodaXml(trzby: List<TrzbaComplete>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<dat:dataPack xmlns:dat="http://www.stormware.cz/schema/version_2/data.xsd" xmlns:inv="http://www.stormware.cz/schema/version_2/invoice.xsd" version="2.0" id="sEET2-Export" ico="12345678" application="sEET2" note="Export z EET 2.0 klienta">""").append("\n")

        trzby.forEachIndexed { index, item ->
            val t = item.trzba
            val resp = item.eetResponse
            sb.append("""  <dat:dataPackItem id="ITEM_${index + 1}" version="2.0">""").append("\n")
            sb.append("""    <inv:invoice version="2.0">""").append("\n")
            sb.append("""      <inv:invoiceHeader>""").append("\n")
            sb.append("""        <inv:invoiceType>issuedInvoice</inv:invoiceType>""").append("\n")
            sb.append("""        <inv:number><inv:numberRequested>${t.cisloDokladu}</inv:numberRequested></inv:number>""").append("\n")
            sb.append("""        <inv:date>${t.datTrzby.substring(0, 10)}</inv:date>""").append("\n")
            sb.append("""        <inv:text>Tržba EET 2.0 - ${t.cisloDokladu}</inv:text>""").append("\n")
            sb.append("""        <inv:partnerIdentity><inv:address><inv:dic>${t.dicPoplatnik}</inv:dic></inv:address></inv:partnerIdentity>""").append("\n")
            if (resp != null) {
                sb.append("""        <inv:eet>""").append("\n")
                if (resp.fik != null) sb.append("""          <inv:fik>${resp.fik}</inv:fik>""").append("\n")
                sb.append("""          <inv:bkp>${resp.bkp}</inv:bkp>""").append("\n")
                sb.append("""          <inv:pkp>${resp.pkp}</inv:pkp>""").append("\n")
                sb.append("""        </inv:eet>""").append("\n")
            }
            sb.append("""      </inv:invoiceHeader>""").append("\n")
            sb.append("""      <inv:invoiceSummary>""").append("\n")
            sb.append("""        <inv:homeCurrency>""").append("\n")
            sb.append("""          <inv:priceNone>0.00</inv:priceNone>""").append("\n")
            val base21 = item.dphList.firstOrNull { it.sazbaDph == 21.0 }?.zaklad ?: 0.0
            val vat21 = item.dphList.firstOrNull { it.sazbaDph == 21.0 }?.dan ?: 0.0
            sb.append("""          <inv:priceHigh>${String.format(Locale.US, "%.2f", base21)}</inv:priceHigh>""").append("\n")
            sb.append("""          <inv:priceHighVAT>${String.format(Locale.US, "%.2f", vat21)}</inv:priceHighVAT>""").append("\n")
            sb.append("""          <inv:priceHighSum>${String.format(Locale.US, "%.2f", t.celkTrzba)}</inv:priceHighSum>""").append("\n")
            sb.append("""          <inv:round><inv:priceRound>0.00</inv:priceRound></inv:round>""").append("\n")
            sb.append("""        </inv:homeCurrency>""").append("\n")
            sb.append("""      </inv:invoiceSummary>""").append("\n")
            sb.append("""    </inv:invoice>""").append("\n")
            sb.append("""  </dat:dataPackItem>""").append("\n")
        }

        sb.append("""</dat:dataPack>""").append("\n")
        return sb.toString()
    }

    fun generateMoneyS3Csv(trzby: List<TrzbaComplete>): String {
        val sb = StringBuilder()
        sb.append("Doklad;Datum;DIC;Celkem;Zaklad21;Dan21;StavEET;FIK;BKP\n")
        for (item in trzby) {
            val t = item.trzba
            val resp = item.eetResponse
            val base21 = item.dphList.firstOrNull { it.sazbaDph == 21.0 }?.zaklad ?: 0.0
            val vat21 = item.dphList.firstOrNull { it.sazbaDph == 21.0 }?.dan ?: 0.0
            sb.append("${t.cisloDokladu};${t.datTrzby};${t.dicPoplatnik};")
            sb.append("${String.format(Locale.US, "%.2f", t.celkTrzba)};")
            sb.append("${String.format(Locale.US, "%.2f", base21)};")
            sb.append("${String.format(Locale.US, "%.2f", vat21)};")
            sb.append("${t.stavEet};${resp?.fik ?: ""};${resp?.bkp ?: ""}\n")
        }
        return sb.toString()
    }

    fun generateJsonLdAudit(trzby: List<TrzbaComplete>): String {
        val sb = StringBuilder()
        sb.append("[\n")
        trzby.forEachIndexed { idx, item ->
            val t = item.trzba
            val resp = item.eetResponse
            val comma = if (idx < trzby.size - 1) "," else ""
            sb.append("  {\n")
            sb.append("    \"@context\": \"https://schema.org\",\n")
            sb.append("    \"@type\": \"Invoice\",\n")
            sb.append("    \"identifier\": \"${t.cisloDokladu}\",\n")
            sb.append("    \"totalPaymentDue\": ${t.celkTrzba},\n")
            sb.append("    \"priceCurrency\": \"CZK\",\n")
            sb.append("    \"taxID\": \"${t.dicPoplatnik}\",\n")
            sb.append("    \"paymentStatus\": \"${t.stavEet}\",\n")
            sb.append("    \"eetFik\": \"${resp?.fik ?: ""}\",\n")
            sb.append("    \"eetBkp\": \"${resp?.bkp ?: ""}\"\n")
            sb.append("  }$comma\n")
        }
        sb.append("]\n")
        return sb.toString()
    }

    fun generateQrCodeReceiptReport(trzby: List<TrzbaComplete>): String {
        val sb = StringBuilder()
        sb.append("=== sEET2 Fiskální Přehled Dokladů s QR Kódy ===\n\n")
        for (item in trzby) {
            val t = item.trzba
            val resp = item.eetResponse
            val fik = resp?.fik ?: "NEPŘIDĚLEN (Offline PKP)"
            val bkp = resp?.bkp ?: "N/A"
            val spaydQr = "SPD*1.0*AM:${String.format(Locale.US, "%.2f", t.celkTrzba)}*CC:CZK*MSG:Trzba-${t.cisloDokladu}*X-EET-BKP:$bkp"
            
            sb.append("Doklad: ${t.cisloDokladu}\n")
            sb.append("DIČ: ${t.dicPoplatnik}\n")
            sb.append("Datum: ${t.datTrzby}\n")
            sb.append("Částka: ${t.celkTrzba} CZK\n")
            sb.append("Stav EET: ${t.stavEet}\n")
            sb.append("FIK: $fik\n")
            sb.append("BKP: $bkp\n")
            sb.append("QR Kód Řetězec: $spaydQr\n")
            sb.append("--------------------------------------------------\n")
        }
        return sb.toString()
    }
}
