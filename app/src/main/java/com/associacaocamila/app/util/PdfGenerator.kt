package com.associacaocamila.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.core.content.FileProvider
import com.associacaocamila.app.data.model.InstitutionalAttendanceSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class InstitutionalReportPeriod(
    val label: String,
    val description: String,
    val monthsBack: Int,
) {
    MONTHLY("Mensal", "Últimos 30 dias / 1 mês", 1),
    QUARTERLY("Trimestral", "Últimos 3 meses", 3),
}

data class InstitutionalReportData(
    val period: InstitutionalReportPeriod,
    val startMillis: Long,
    val endMillis: Long,
    val totalUniqueBeneficiaries: Int,
    val withProfileCount: Int,
    val programDistribution: List<Pair<String, Int>>,
    val ageDistribution: List<Pair<String, Int>>,
    val genderDistribution: List<Pair<String, Int>>,
    val attendanceSummary: InstitutionalAttendanceSummary,
)

/**
 * Gerador nativo (PdfDocument) do Relatório Gerencial Institucional da Associação Camila
 * para prestação de contas mensal e trimestral.
 */
object PdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 28f
    private const val FOOTER_RESERVED_HEIGHT = 96f

    private val COLOR_GREEN = Color.parseColor("#00A669")
    private val COLOR_GREEN_DARK = Color.parseColor("#007A4D")
    private val COLOR_ORANGE = Color.parseColor("#F68A1E")
    private val COLOR_GRAY = Color.parseColor("#7C7C7C")
    private val COLOR_TEXT_DARK = Color.parseColor("#1E293B")
    private val COLOR_BORDER = Color.parseColor("#E2E8F0")
    private val COLOR_SURFACE_ALT = Color.parseColor("#F8FAFC")
    private val COLOR_GREEN_SOFT = Color.parseColor("#E8F5E9")
    private val COLOR_ORANGE_SOFT = Color.parseColor("#FFF3E0")
    private val COLOR_RED = Color.parseColor("#C62828")
    private val COLOR_RED_SOFT = Color.parseColor("#FFEBEE")
    private val COLOR_BAR_TRACK = Color.parseColor("#E5E7EB")

    fun calculatePeriodRange(
        period: InstitutionalReportPeriod,
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<Long, Long> {
        val endCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val startCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, -period.monthsBack)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    suspend fun generateInstitutionalReportPdf(
        context: Context,
        data: InstitutionalReportData,
    ): File = withContext(Dispatchers.IO) {
        val pdfDocument = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        val endX = PAGE_WIDTH - MARGIN_X
        val contentWidth = endX - MARGIN_X
        val ptBr = Locale.forLanguageTag("pt-BR")
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", ptBr)
        val emitDateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", ptBr)

        val startStr = dateFormat.format(Date(data.startMillis))
        val endStr = dateFormat.format(Date(data.endMillis))
        val emitStr = emitDateFormat.format(Date())

        var pageNumber = 1
        var page = pdfDocument.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas = page.canvas
        var currentY = 0f

        fun drawPageBottomBar(targetCanvas: Canvas, pNumber: Int, includeSignature: Boolean) {
            if (includeSignature) {
                val sigY = PAGE_HEIGHT - 64f
                paint.color = COLOR_GRAY
                paint.strokeWidth = 1f
                targetCanvas.drawLine(PAGE_WIDTH / 2f - 120f, sigY, PAGE_WIDTH / 2f + 120f, sigY, paint)

                textPaint.textAlign = Paint.Align.CENTER
                textPaint.color = COLOR_TEXT_DARK
                textPaint.textSize = 9f
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                targetCanvas.drawText("Coordenação Técnica — Associação Camila", PAGE_WIDTH / 2f, sigY + 13f, textPaint)

                textPaint.color = COLOR_GRAY
                textPaint.textSize = 8f
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                targetCanvas.drawText(
                    "Assinatura e Carimbo • Prestação de Contas (${data.period.label})",
                    PAGE_WIDTH / 2f,
                    sigY + 25f,
                    textPaint,
                )
            }

            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = COLOR_GREEN_DARK
            textPaint.textSize = 8.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            targetCanvas.drawText(
                "ASSOCIAÇÃO CAMILA • EM DEFESA E VALORIZAÇÃO DA VIDA",
                PAGE_WIDTH / 2f,
                PAGE_HEIGHT - 16f,
                textPaint,
            )

            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.color = COLOR_GRAY
            textPaint.textSize = 8f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            targetCanvas.drawText("Página $pNumber", endX, PAGE_HEIGHT - 16f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT
        }

        fun startContinuationPage() {
            drawPageBottomBar(canvas, pageNumber, includeSignature = false)
            pdfDocument.finishPage(page)
            pageNumber++
            page = pdfDocument.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            canvas = page.canvas

            paint.color = COLOR_GREEN
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 40f, paint)

            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = Color.WHITE
            textPaint.textSize = 11f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(
                "Associação Camila • Relatório Gerencial (${data.period.label})",
                MARGIN_X,
                25f,
                textPaint,
            )

            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = 8.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Referência: $startStr a $endStr", endX, 25f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT

            currentY = 56f
        }

        fun ensureSpace(requiredHeight: Float) {
            if (currentY + requiredHeight > PAGE_HEIGHT - FOOTER_RESERVED_HEIGHT) {
                startContinuationPage()
            }
        }

        fun drawSectionHeader(title: String, subtitle: String, accentColor: Int) {
            paint.color = accentColor
            canvas.drawRoundRect(MARGIN_X, currentY, MARGIN_X + 4f, currentY + 24f, 2f, 2f, paint)

            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = accentColor
            textPaint.textSize = 11.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(title, MARGIN_X + 12f, currentY + 11f, textPaint)

            textPaint.color = COLOR_GRAY
            textPaint.textSize = 8.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(subtitle, MARGIN_X + 12f, currentY + 23f, textPaint)

            currentY += 32f
        }

        fun drawKpiCard(
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            label: String,
            value: String,
            bgColor: Int,
            accentColor: Int,
        ) {
            paint.color = bgColor
            canvas.drawRoundRect(x, y, x + width, y + height, 6f, 6f, paint)

            paint.color = COLOR_BORDER
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRoundRect(x, y, x + width, y + height, 6f, 6f, paint)
            paint.style = Paint.Style.FILL

            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = COLOR_GRAY
            textPaint.textSize = 7.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(label, x + width / 2f, y + 16f, textPaint)

            textPaint.color = accentColor
            textPaint.textSize = 15f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(value, x + width / 2f, y + 37f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT
        }

        // 1. Cabeçalho Oficial Timbrado (CamilaGreen #00A669)
        paint.color = COLOR_GREEN
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 76f, paint)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Color.WHITE
        textPaint.textSize = 17f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Associação Camila", MARGIN_X, 28f, textPaint)

        textPaint.textSize = 11f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("Relatório Gerencial Institucional • Prestação de Contas", MARGIN_X, 46f, textPaint)

        textPaint.textSize = 8.5f
        textPaint.color = Color.parseColor("#E6FFFFFF")
        canvas.drawText("Panorama CadÚnico, Assiduidade e Busca Ativa", MARGIN_X, 62f, textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.color = Color.WHITE
        textPaint.textSize = 9.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Período: ${data.period.label}", endX, 28f, textPaint)

        textPaint.textSize = 8.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("$startStr a $endStr", endX, 44f, textPaint)
        canvas.drawText("Emissão: $emitStr", endX, 60f, textPaint)
        textPaint.textAlign = Paint.Align.LEFT

        currentY = 92f

        // 2. BLOCO 1 — PANORAMA DE ATENDIDOS (CADÚNICO)
        drawSectionHeader(
            title = "BLOCO 1 — PANORAMA DE ATENDIDOS (CADÚNICO)",
            subtitle = "Contagem única sem duplicidade por ID individual",
            accentColor = COLOR_GREEN_DARK,
        )

        val kpiGap = 8f
        val kpi3Width = (contentWidth - kpiGap * 2) / 3f
        val kpiHeight = 48f
        drawKpiCard(
            x = MARGIN_X,
            y = currentY,
            width = kpi3Width,
            height = kpiHeight,
            label = "TOTAL ÚNICO DE ATENDIDOS",
            value = data.totalUniqueBeneficiaries.toString(),
            bgColor = COLOR_GREEN_SOFT,
            accentColor = COLOR_GREEN_DARK,
        )
        drawKpiCard(
            x = MARGIN_X + kpi3Width + kpiGap,
            y = currentY,
            width = kpi3Width,
            height = kpiHeight,
            label = "FICHAS CADÚNICO COMPLETAS",
            value = data.withProfileCount.toString(),
            bgColor = COLOR_SURFACE_ALT,
            accentColor = COLOR_GREEN,
        )
        val profileCoverage = if (data.totalUniqueBeneficiaries > 0) {
            ((data.withProfileCount.toFloat() / data.totalUniqueBeneficiaries) * 100f).roundToInt()
        } else {
            0
        }
        drawKpiCard(
            x = MARGIN_X + (kpi3Width + kpiGap) * 2,
            y = currentY,
            width = kpi3Width,
            height = kpiHeight,
            label = "COBERTURA DE CADASTRO",
            value = "$profileCoverage%",
            bgColor = COLOR_ORANGE_SOFT,
            accentColor = COLOR_ORANGE,
        )
        currentY += kpiHeight + 12f

        // Sub-bloco: Distribuição por Programa Social
        val programRows = data.programDistribution
        val programBoxHeight = 32f + max(1, programRows.size) * 18f + 10f
        ensureSpace(programBoxHeight)

        paint.color = COLOR_SURFACE_ALT
        canvas.drawRoundRect(MARGIN_X, currentY, endX, currentY + programBoxHeight, 6f, 6f, paint)
        paint.color = COLOR_BORDER
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        canvas.drawRoundRect(MARGIN_X, currentY, endX, currentY + programBoxHeight, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        textPaint.color = COLOR_TEXT_DARK
        textPaint.textSize = 9.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Distribuição por Programa Social", MARGIN_X + 12f, currentY + 18f, textPaint)

        textPaint.color = COLOR_GRAY
        textPaint.textSize = 8f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Base: ${data.totalUniqueBeneficiaries} atendido(s) único(s)", endX - 12f, currentY + 18f, textPaint)
        textPaint.textAlign = Paint.Align.LEFT

        var rowY = currentY + 34f
        val barStartX = MARGIN_X + 145f
        val barMaxWidth = contentWidth - 235f
        programRows.forEach { (programName, count) ->
            val pct = if (data.totalUniqueBeneficiaries > 0) {
                ((count.toFloat() / data.totalUniqueBeneficiaries) * 100f).roundToInt()
            } else {
                0
            }
            val fraction = if (data.totalUniqueBeneficiaries > 0) {
                (count.toFloat() / data.totalUniqueBeneficiaries).coerceIn(0f, 1f)
            } else {
                0f
            }

            textPaint.color = COLOR_TEXT_DARK
            textPaint.textSize = 9f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(programName, MARGIN_X + 12f, rowY + 8f, textPaint)

            paint.color = COLOR_BAR_TRACK
            canvas.drawRoundRect(barStartX, rowY + 1f, barStartX + barMaxWidth, rowY + 9f, 4f, 4f, paint)
            if (fraction > 0f) {
                paint.color = COLOR_GREEN
                canvas.drawRoundRect(
                    barStartX,
                    rowY + 1f,
                    barStartX + max(6f, barMaxWidth * fraction),
                    rowY + 9f,
                    4f,
                    4f,
                    paint,
                )
            }

            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.color = COLOR_TEXT_DARK
            textPaint.textSize = 8.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("$count ($pct%)", endX - 12f, rowY + 8f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT

            rowY += 18f
        }
        currentY += programBoxHeight + 12f

        // Sub-bloco: Faixa Etária & Gênero lado a lado
        val colGap = 10f
        val colWidth = (contentWidth - colGap) / 2f
        val maxDemoRows = max(1, max(data.ageDistribution.size, data.genderDistribution.size))
        val demoBoxHeight = 32f + maxDemoRows * 17f + 10f
        ensureSpace(demoBoxHeight)

        fun drawCompactDistributionCard(
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            title: String,
            items: List<Pair<String, Int>>,
            barColor: Int,
        ) {
            paint.color = COLOR_SURFACE_ALT
            canvas.drawRoundRect(x, y, x + width, y + height, 6f, 6f, paint)
            paint.color = COLOR_BORDER
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRoundRect(x, y, x + width, y + height, 6f, 6f, paint)
            paint.style = Paint.Style.FILL

            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = COLOR_TEXT_DARK
            textPaint.textSize = 9.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(title, x + 10f, y + 18f, textPaint)

            var itemY = y + 33f
            val innerBarX = x + 98f
            val innerBarW = width - 160f

            items.forEach { (label, count) ->
                val pct = if (data.totalUniqueBeneficiaries > 0) {
                    ((count.toFloat() / data.totalUniqueBeneficiaries) * 100f).roundToInt()
                } else {
                    0
                }
                val fraction = if (data.totalUniqueBeneficiaries > 0) {
                    (count.toFloat() / data.totalUniqueBeneficiaries).coerceIn(0f, 1f)
                } else {
                    0f
                }

                val truncatedLabel = if (label.length > 16) label.take(14) + "…" else label
                textPaint.color = COLOR_TEXT_DARK
                textPaint.textSize = 8.2f
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                canvas.drawText(truncatedLabel, x + 10f, itemY + 8f, textPaint)

                paint.color = COLOR_BAR_TRACK
                canvas.drawRoundRect(innerBarX, itemY + 2f, innerBarX + innerBarW, itemY + 8f, 3f, 3f, paint)
                if (fraction > 0f && innerBarW > 0f) {
                    paint.color = barColor
                    canvas.drawRoundRect(
                        innerBarX,
                        itemY + 2f,
                        innerBarX + max(5f, innerBarW * fraction),
                        itemY + 8f,
                        3f,
                        3f,
                        paint,
                    )
                }

                textPaint.textAlign = Paint.Align.RIGHT
                textPaint.color = COLOR_TEXT_DARK
                textPaint.textSize = 8f
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText("$count ($pct%)", x + width - 10f, itemY + 8f, textPaint)
                textPaint.textAlign = Paint.Align.LEFT

                itemY += 17f
            }
        }

        drawCompactDistributionCard(
            x = MARGIN_X,
            y = currentY,
            width = colWidth,
            height = demoBoxHeight,
            title = "Distribuição por Faixa Etária",
            items = data.ageDistribution,
            barColor = COLOR_ORANGE,
        )
        drawCompactDistributionCard(
            x = MARGIN_X + colWidth + colGap,
            y = currentY,
            width = colWidth,
            height = demoBoxHeight,
            title = "Distribuição por Gênero",
            items = data.genderDistribution,
            barColor = COLOR_GREEN,
        )
        currentY += demoBoxHeight + 18f

        // 3. BLOCO 2 — ASSIDUIDADE E BUSCA ATIVA
        ensureSpace(190f)

        drawSectionHeader(
            title = "BLOCO 2 — ASSIDUIDADE E BUSCA ATIVA (${data.period.label.uppercase()})",
            subtitle = "Frequência consolidada no período e acompanhamento preventivo de evasão",
            accentColor = COLOR_ORANGE,
        )

        val summary = data.attendanceSummary
        val evaluatedTotal = summary.totalPresencesInPeriod + summary.totalAbsencesInPeriod
        val attendanceRateStr = if (evaluatedTotal > 0) {
            "${summary.averageAttendanceRate.roundToInt()}%"
        } else {
            "S/ reg."
        }
        val attendanceAccent = when {
            evaluatedTotal == 0 -> COLOR_GRAY
            summary.averageAttendanceRate >= 75f -> COLOR_GREEN_DARK
            summary.averageAttendanceRate >= 50f -> COLOR_ORANGE
            else -> COLOR_RED
        }

        val kpi4Width = (contentWidth - kpiGap * 3) / 4f
        drawKpiCard(
            x = MARGIN_X,
            y = currentY,
            width = kpi4Width,
            height = kpiHeight,
            label = "PRESENÇA MÉDIA",
            value = attendanceRateStr,
            bgColor = if (evaluatedTotal > 0 && summary.averageAttendanceRate >= 75f) COLOR_GREEN_SOFT else COLOR_SURFACE_ALT,
            accentColor = attendanceAccent,
        )
        drawKpiCard(
            x = MARGIN_X + kpi4Width + kpiGap,
            y = currentY,
            width = kpi4Width,
            height = kpiHeight,
            label = "SINAIS DE ATENÇÃO",
            value = summary.warningAlertsCount.toString(),
            bgColor = COLOR_ORANGE_SOFT,
            accentColor = COLOR_ORANGE,
        )
        drawKpiCard(
            x = MARGIN_X + (kpi4Width + kpiGap) * 2,
            y = currentY,
            width = kpi4Width,
            height = kpiHeight,
            label = "CRÍTICOS (30+ DIAS)",
            value = summary.criticalAlertsCount.toString(),
            bgColor = COLOR_RED_SOFT,
            accentColor = COLOR_RED,
        )
        drawKpiCard(
            x = MARGIN_X + (kpi4Width + kpiGap) * 3,
            y = currentY,
            width = kpi4Width,
            height = kpiHeight,
            label = "TRATATIVAS NO PERÍODO",
            value = summary.activeSearchLogsInPeriodCount.toString(),
            bgColor = COLOR_GREEN_SOFT,
            accentColor = COLOR_GREEN_DARK,
        )
        currentY += kpiHeight + 12f

        // Caixa descritiva de assiduidade e busca ativa
        val notesHeight = 76f
        ensureSpace(notesHeight)
        paint.color = COLOR_SURFACE_ALT
        canvas.drawRoundRect(MARGIN_X, currentY, endX, currentY + notesHeight, 6f, 6f, paint)
        paint.color = COLOR_BORDER
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        canvas.drawRoundRect(MARGIN_X, currentY, endX, currentY + notesHeight, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = COLOR_TEXT_DARK
        textPaint.textSize = 9f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Síntese Operacional do Período ($startStr a $endStr)", MARGIN_X + 12f, currentY + 18f, textPaint)

        textPaint.textSize = 8.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.color = COLOR_TEXT_DARK
        canvas.drawText(
            "• Chamadas registradas no período: ${summary.totalSessionsInPeriod} | Presenças: ${summary.totalPresencesInPeriod} | Faltas: ${summary.totalAbsencesInPeriod}",
            MARGIN_X + 12f,
            currentY + 35f,
            textPaint,
        )
        canvas.drawText(
            "• Sinais de alerta ativos: ${summary.warningAlertsCount} em Atenção e ${summary.criticalAlertsCount} Crítico(s) (30+ dias sem presença ou < 50%)",
            MARGIN_X + 12f,
            currentY + 50f,
            textPaint,
        )
        canvas.drawText(
            "• Tratativas de Busca Ativa registradas: ${summary.activeSearchLogsInPeriodCount} no período (${summary.totalActiveSearchLogsCount} no histórico total)",
            MARGIN_X + 12f,
            currentY + 65f,
            textPaint,
        )

        // 4. Rodapé Final com Assinatura da Coordenação Técnica
        drawPageBottomBar(canvas, pageNumber, includeSignature = true)
        pdfDocument.finishPage(page)

        val fileTag = if (data.period == InstitutionalReportPeriod.MONTHLY) "mensal" else "trimestral"
        val outputFile = File(context.cacheDir, "relatorio_gerencial_${fileTag}.pdf")
        if (outputFile.exists()) {
            outputFile.delete()
        }
        FileOutputStream(outputFile).use { fos ->
            pdfDocument.writeTo(fos)
        }
        pdfDocument.close()

        outputFile
    }

    fun sharePdf(context: Context, file: File) {
        runCatching {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Relatório Gerencial Institucional - Associação Camila")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Segue em anexo o Relatório Gerencial Institucional (Prestação de Contas) da Associação Camila.",
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Compartilhar Relatório Gerencial").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure { ex ->
            Toast.makeText(
                context,
                "Não foi possível compartilhar o PDF: ${ex.localizedMessage}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
