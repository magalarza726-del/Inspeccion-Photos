package ec.espol.inspeccionphotos

/**
 * Paginación única del anexo VT compartida por PDF y Excel.
 * 2, 3 o 4 columnas y 2, 3 o 4 filas en páginas de fotos normales.
 * El cierre reserva una única fila superior para observaciones y firmas.
 */
internal object VtPhotoLayout {
    fun columns(report: VtReport) = report.photoColumns.coerceIn(2, 4)
    fun rows(report: VtReport) = report.photoRows.coerceIn(2, 4)
    fun capacity(report: VtReport) = columns(report) * rows(report)

    fun groups(photos: List<VtEvidence>, report: VtReport): List<List<VtEvidence>> {
        val closingCount = minOf(columns(report), photos.size)
        val regular = photos.dropLast(closingCount)
        return regular.chunked(capacity(report)) + listOf(photos.takeLast(closingCount))
    }
}
