package ec.espol.inspeccionphotos

/** Misma cuadrícula 2..4 × 2..4 en todas las páginas de fotos de PDF y Excel.
 * La página de observaciones y firmas se agrega por separado en ambos.
 */
internal object VtPhotoLayout {
    fun columns(report: VtReport) = report.photoColumns.coerceIn(2, 4)
    fun rows(report: VtReport) = report.photoRows.coerceIn(2, 4)
    fun capacity(report: VtReport) = columns(report) * rows(report)
    fun groups(photos: List<VtEvidence>, report: VtReport): List<List<VtEvidence>> =
        photos.chunked(capacity(report))
}
