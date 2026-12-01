package ec.espol.inspeccionphotos

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Registro técnico VT independiente de la estructura fotográfica.
 * No almacena copias de imágenes: usa las fotos de la carpeta y sus descendientes.
 * No impone límites artificiales a juntas, fotos u observaciones.
 */
data class VtJoint(
    val id: String = UUID.randomUUID().toString(),
    val number: String = "",
    val element: String = "",
    val jointType: String = "",
    val totalLengthM: String = "",
    val inspectedLengthM: String = "",
    val welderStamp: String = "",
    val evaluation: String = "TOTAL",
    val defect: String = "N/A",
    val result: String = "PENDIENTE",
    val reinspection: String = "N/A",
    val observations: String = ""
)

data class VtReport(
    val folderId: String,
    val number: String = "",
    val revision: String = "001",
    val reportDate: String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date()),
    val preparedBy: String = "",
    val client: String = "",
    val project: String = "",
    val testLocation: String = "",
    val contractor: String = "",
    val supervisor: String = "",
    val reference: String = "",
    val welders: String = "",
    val material: String = "",
    val batch: String = "",
    val process: String = "",
    val wps: String = "",
    val norm: String = "AWS B1.11",
    val acceptanceCriteria: String = "AWS D1.1:2025, cap. 8, tabla 8.1",
    val technique: String = "Inspección visual directa",
    val equipment: String = "",
    val illumination: String = "",
    val temperature: String = "",
    val generalNotes: String = "",
    val inspectedBy: String = "",
    val reviewedBy: String = "",
    val approvedBy: String = "",
    val inspectedRole: String = "",
    val reviewedRole: String = "",
    val approvedRole: String = "",
    val inspectedDate: String = "",
    val reviewedDate: String = "",
    val approvedDate: String = "",
    val joints: List<VtJoint> = emptyList(),
    /** ID persistente de fotografía -> ID de junta. Se migran rutas antiguas al abrir. */
    val photoJointIds: Map<String, String> = emptyMap(),
    /** Celdas editables de las primeras dos páginas del formato Excel oficial.
     * Las claves son referencias originales, por ejemplo W16 o AE96.
     * Nunca se escriben dentro de celdas nuevas ni se altera la plantilla.
     */
    val officialCells: Map<String, String> = emptyMap(),
    /** Cuadrícula fotográfica configurable, solo anexo (2 a 4 por eje). */
    val photoColumns: Int = 2,
    val photoRows: Int = 3,
    val showPhotoNames: Boolean = true,
    /** Marco exterior que agrupa todas las fotografías de cada página. */
    val showPhotoPageFrame: Boolean = true,
    /** Mostrar la tabla de Detalle de Inspección. Oculta por defecto. */
    val showInspectionDetail: Boolean = false,
    /** Identificadores locales de la biblioteca de logos; vacío = logos originales. */
    val leftLogoId: String = "",
    val rightLogoId: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class VtEvidence(val photo: PhotoItem, val folderPath: String, val folderId: String) {
    val path: String get() = photo.path
    val key: String get() = photo.id
}

object VtEvidenceCollector {
    /** Incluye todas las fotos de la carpeta y sus subcarpetas, sin límite de 20. */
    fun collect(root: Inspection): List<VtEvidence> {
        val output = mutableListOf<VtEvidence>()
        fun visit(folder: Inspection, prefix: String) {
            val path = if (prefix.isBlank()) folder.name else "$prefix / ${folder.name}"
            folder.photos.forEach { output += VtEvidence(it, path, folder.id) }
            folder.children.forEach { visit(it, path) }
        }
        visit(root, "")
        return output.distinctBy { it.path }
    }
}

/** Advertencias editables: nunca sustituye la evaluación técnica del inspector. */
object VtReportChecks {
    fun warnings(report: VtReport, photos: List<VtEvidence>): List<String> = buildList {
        if (report.number.isBlank()) add("Falta el número de informe.")
        if (report.client.isBlank()) add("Falta el cliente.")
        if (report.project.isBlank()) add("Falta el nombre del proyecto.")
        if (report.norm.isBlank() || report.acceptanceCriteria.isBlank()) {
            add("Revisa la norma y los criterios de aceptación.")
        }
        if (report.joints.isEmpty()) add("Todavía no se han registrado juntas.")
        val pending=report.joints.count { it.result=="PENDIENTE" }
        if (pending>0) add("$pending junta(s) sin decisión del inspector.")
        val duplicates=report.joints.map { it.number.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().filterValues { it>1 }.keys
        if (duplicates.isNotEmpty()) add("Códigos de junta repetidos: ${duplicates.take(5).joinToString()}.")
        val invalidLength=report.joints.count { joint ->
            val total=joint.totalLengthM.trim().replace(',', '.').toDoubleOrNull()
            val tested=joint.inspectedLengthM.trim().replace(',', '.').toDoubleOrNull()
            (joint.totalLengthM.isNotBlank() && (total==null || total<=0.0)) ||
            (joint.inspectedLengthM.isNotBlank() && (tested==null || tested<0.0)) ||
            (total!=null && tested!=null && tested>total)
        }
        if (invalidLength>0) add("$invalidLength junta(s) con longitudes inválidas o inspeccionadas mayores a la longitud total.")
        if (photos.isEmpty()) add("Aún no hay evidencias fotográficas.")
        val missingPhotos=photos.count { photo ->
            val file=File(photo.path)
            !file.isFile || file.length()<=0L
        }
        if (missingPhotos>0) add("$missingPhotos fotografía(s) no están disponibles en el almacenamiento.")
    }
}

class VtReportStore(context: Context) {
    private val file = File(context.filesDir, "vt_visual_reports.json")
    private val backup = File(context.filesDir, "vt_visual_reports.backup.json")
    /** Parámetros reutilizables por usuario, sin número, fecha, proyecto ni evidencias. */
    private val defaultsFile = File(context.filesDir, "vt_official_defaults.json")

    private fun jointToJson(j: VtJoint) = JSONObject().apply {
        put("id",j.id); put("number",j.number); put("element",j.element); put("jointType",j.jointType)
        put("totalLengthM",j.totalLengthM);put("inspectedLengthM",j.inspectedLengthM)
        put("welderStamp",j.welderStamp);put("evaluation",j.evaluation);put("defect",j.defect)
        put("result",j.result);put("reinspection",j.reinspection);put("observations",j.observations)
    }
    private fun jointFromJson(j: JSONObject) = VtJoint(
        id=j.optString("id").ifBlank { UUID.randomUUID().toString() },
        number=j.optString("number"),element=j.optString("element"),
        jointType=j.optString("jointType"),totalLengthM=j.optString("totalLengthM"),
        inspectedLengthM=j.optString("inspectedLengthM"),welderStamp=j.optString("welderStamp"),
        evaluation=j.optString("evaluation","TOTAL"),defect=j.optString("defect","N/A"),
        result=j.optString("result","PENDIENTE"),reinspection=j.optString("reinspection","N/A"),
        observations=j.optString("observations")
    )
    private fun toJson(r: VtReport) = JSONObject().apply {
        put("folderId",r.folderId);put("number",r.number);put("revision",r.revision)
        put("reportDate",r.reportDate);put("preparedBy",r.preparedBy);put("client",r.client)
        put("project",r.project);put("testLocation",r.testLocation);put("contractor",r.contractor)
        put("supervisor",r.supervisor);put("reference",r.reference);put("welders",r.welders)
        put("material",r.material);put("batch",r.batch);put("process",r.process);put("wps",r.wps)
        put("norm",r.norm);put("acceptanceCriteria",r.acceptanceCriteria)
        put("technique",r.technique);put("equipment",r.equipment);put("illumination",r.illumination)
        put("temperature",r.temperature);put("generalNotes",r.generalNotes)
        put("inspectedBy",r.inspectedBy);put("reviewedBy",r.reviewedBy);put("approvedBy",r.approvedBy)
        put("inspectedRole",r.inspectedRole);put("reviewedRole",r.reviewedRole)
        put("approvedRole",r.approvedRole)
        put("inspectedDate",r.inspectedDate);put("reviewedDate",r.reviewedDate)
        put("approvedDate",r.approvedDate)
        put("updatedAt",r.updatedAt)
        put("joints",JSONArray(r.joints.map(::jointToJson)))
        put("photoJointIds",JSONObject(r.photoJointIds))
        put("officialCells", JSONObject(r.officialCells))
        put("photoColumns", r.photoColumns.coerceIn(2,4))
        put("photoRows", r.photoRows.coerceIn(2,4))
        put("showPhotoNames", r.showPhotoNames)
        put("showPhotoPageFrame", r.showPhotoPageFrame)
        put("showInspectionDetail", r.showInspectionDetail)
        put("leftLogoId", r.leftLogoId)
        put("rightLogoId", r.rightLogoId)
    }
    private fun fromJson(j:JSONObject) : VtReport {
        val a=j.optJSONArray("joints")?:JSONArray()
        val ids=j.optJSONObject("photoJointIds")?:JSONObject()
        return VtReport(
            folderId=j.optString("folderId"),number=j.optString("number"),
            revision=j.optString("revision","001"),reportDate=j.optString("reportDate"),
            preparedBy=j.optString("preparedBy"),client=j.optString("client"),
            project=j.optString("project"),testLocation=j.optString("testLocation"),
            contractor=j.optString("contractor"),supervisor=j.optString("supervisor"),
            reference=j.optString("reference"),welders=j.optString("welders"),
            material=j.optString("material"),batch=j.optString("batch"),
            process=j.optString("process"),wps=j.optString("wps"),
            norm=j.optString("norm","AWS B1.11"),
            acceptanceCriteria=j.optString("acceptanceCriteria","AWS D1.1:2025, cap. 8, tabla 8.1"),
            technique=j.optString("technique","Inspección visual directa"),
            equipment=j.optString("equipment"),illumination=j.optString("illumination"),
            temperature=j.optString("temperature"),generalNotes=j.optString("generalNotes"),
            inspectedBy=j.optString("inspectedBy"),reviewedBy=j.optString("reviewedBy"),
            approvedBy=j.optString("approvedBy"),
            inspectedRole=j.optString("inspectedRole"),
            reviewedRole=j.optString("reviewedRole"),
            approvedRole=j.optString("approvedRole"),
            inspectedDate=j.optString("inspectedDate"),
            reviewedDate=j.optString("reviewedDate"),
            approvedDate=j.optString("approvedDate"),
            joints=List(a.length()) { jointFromJson(a.getJSONObject(it)) },
            photoJointIds=ids.keys().asSequence().associateWith { ids.optString(it) },
            officialCells=j.optJSONObject("officialCells")?.let { cellMap ->
                cellMap.keys().asSequence().associateWith { cellMap.optString(it) }
            }.orEmpty(),
            photoColumns=j.optInt("photoColumns",2).coerceIn(2,4),
            photoRows=j.optInt("photoRows",3).coerceIn(2,4),
            showPhotoNames=j.optBoolean("showPhotoNames",true),
            showPhotoPageFrame=j.optBoolean("showPhotoPageFrame",true),
            showInspectionDetail=j.optBoolean("showInspectionDetail",false),
            leftLogoId=j.optString("leftLogoId"),
            rightLogoId=j.optString("rightLogoId"),
            updatedAt=j.optLong("updatedAt")
        )
    }
    /** Nunca convierte silenciosamente una base VT corrupta en una base vacía. */
    private fun readAll() : JSONObject {
        if (!file.exists() && !backup.exists()) return JSONObject()
        return runCatching { JSONObject(file.readText()) }.getOrElse {
            runCatching { JSONObject(backup.readText()) }.getOrElse {
                error("No se pudieron leer los reportes VT. Se conservaron los archivos originales.")
            }
        }
    }

    fun load(folderId: String): VtReport? = runCatching {
        readAll().optJSONObject(folderId)?.let(::fromJson)
    }.getOrNull()

    private fun writeAll(all: JSONObject) {
        val tmp=File(file.parentFile,"vt_visual_reports.tmp")
        tmp.writeText(all.toString())
        // Mantener una copia buena anterior; ante corrupción no sobrescribirla.
        if (file.exists() && runCatching { JSONObject(file.readText()) }.isSuccess) {
            file.copyTo(backup, overwrite=true)
        }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file,overwrite=true)
            tmp.delete()
        }
    }

    @Synchronized fun save(report: VtReport) {
        val all=readAll()
        all.put(report.folderId,toJson(report.copy(updatedAt=System.currentTimeMillis())))
        writeAll(all)
    }

    fun exportReport(folderId: String): String? =
        load(folderId)?.let { toJson(it).toString(2) }

    fun importReport(payload: String, destinationFolderId: String) {
        val restored=fromJson(JSONObject(payload)).copy(folderId=destinationFolderId)
        save(restored)
    }

    /** Exportación O(n): la base se lee una sola vez, aunque haya cientos de carpetas. */
    fun exportTree(root: Inspection): String? {
        val all=readAll()
        val records=JSONArray()
        fun add(folder: Inspection) {
            all.optJSONObject(folder.id)?.let { records.put(it) }
            folder.children.forEach(::add)
        }
        add(root)
        if (records.length()==0) return null
        return JSONObject().apply {
            put("format","inspeccion-photos-vt-reports")
            put("version",1)
            put("reports",records)
        }.toString(2)
    }

    /** Restauración atómica de varios registros: no reescribir toda la base por carpeta. */
    @Synchronized fun importTree(payload: String, folderIdMap: Map<String,String>) {
        val obj=JSONObject(payload)
        require(obj.optString("format")=="inspeccion-photos-vt-reports") {
            "El respaldo VT no tiene un formato compatible"
        }
        val reports=obj.optJSONArray("reports") ?: JSONArray()
        val all=readAll()
        var changed=false
        for (i in 0 until reports.length()) {
            val report=fromJson(reports.getJSONObject(i))
            val newId=folderIdMap[report.folderId] ?: continue
            all.put(newId,toJson(report.copy(folderId=newId)))
            changed=true
        }
        if (changed) writeAll(all)
    }

    /** Copiar todo el subárbol y remapear asociaciones una sola vez por operación. */
    @Synchronized fun duplicateTree(source: Inspection, copy: Inspection) {
        val all=readAll()
        var changed=false
        fun visit(a: Inspection, b: Inspection) {
            all.optJSONObject(a.id)?.let { raw ->
                val original=normalizeLinks(fromJson(raw),VtEvidenceCollector.collect(a))
                val mappedIds=mutableMapOf<String,String>()
                fun mapPhotos(from:Inspection,to:Inspection) {
                    from.photos.zip(to.photos).forEach { (oldPhoto,newPhoto) ->
                        mappedIds[oldPhoto.id] = newPhoto.id
                    }
                    from.children.zip(to.children).forEach { (oldChild,newChild) ->
                        mapPhotos(oldChild,newChild)
                    }
                }
                mapPhotos(a,b)
                val links=original.photoJointIds.mapKeys { (id,_) -> mappedIds[id] ?: id }
                all.put(b.id,toJson(original.copy(folderId=b.id,photoJointIds=links)))
                changed=true
            }
            a.children.zip(b.children).forEach { (oldChild,newChild) -> visit(oldChild,newChild) }
        }
        visit(source,copy)
        if (changed) writeAll(all)
    }

    /** Actualiza asociaciones antiguas basadas en rutas al ID estable de cada foto. */
    fun normalizeLinks(report: VtReport, evidence: List<VtEvidence>): VtReport {
        if (report.photoJointIds.isEmpty()) return report
        val links = report.photoJointIds.toMutableMap()
        evidence.forEach { photo ->
            val old = links.remove(photo.path)
            if (old != null && photo.key !in links) links[photo.key] = old
        }
        return if (links == report.photoJointIds) report else report.copy(photoJointIds = links)
    }

    /** Guarda solo los valores que se suelen repetir entre informes.
     * No guarda resultados de juntas, fotografías ni datos particulares del proyecto.
     */
    @Synchronized fun saveDefaults(report: VtReport) {
        val reusable = report.copy(
            folderId = "DEFAULT", number = "", revision = "001",
            reportDate = "", project = "", testLocation = "",
            inspectedDate = "", reviewedDate = "", approvedDate = "",
            reference = "", generalNotes = "",
            joints = emptyList(), photoJointIds = emptyMap(),
            // Los códigos de celda del documento formal quedan intactos,
            // salvo números de informe, fecha y observaciones particulares.
            officialCells = report.officialCells.filterKeys { ref ->
                ref !in setOf("AB10","AB78","G11","G79","G13","G81",
                    "G14","G82","G18","G86","AB12","AB80") &&
                    !ref.matches(Regex("^(?:A|C|F|I|K|M|P|R|T|W|Z|AC|AF)(5[0-9]|6[0-3])$"))
            }
        )
        val temp = File(defaultsFile.parentFile, "vt_official_defaults.tmp")
        temp.writeText(toJson(reusable).toString())
        if (!temp.renameTo(defaultsFile)) {
            temp.copyTo(defaultsFile, overwrite = true)
            temp.delete()
        }
    }

    fun loadDefaults(): VtReport? = runCatching {
        if (!defaultsFile.exists()) null
        else fromJson(JSONObject(defaultsFile.readText()))
    }.getOrNull()

    /** En un nuevo informe se utilizan las preferencias guardadas como base,
     * pero el proyecto, la fecha y los registros siempre son nuevos.
     */
    fun fresh(folder: Inspection, companyName: String = ""): VtReport {
        val base = loadDefaults() ?: VtReport(folderId = folder.id)
        return base.copy(
            folderId = folder.id,
            number = folder.ot,
            reportDate = SimpleDateFormat("dd/MM/yyyy",Locale.getDefault()).format(Date()),
            inspectedDate = "", reviewedDate = "", approvedDate = "",
            project = folder.name,
            testLocation = "",
            reference = "Inspección visual de soldaduras — ${folder.name}",
            generalNotes = folder.generalObs,
            joints = emptyList(),
            photoJointIds = emptyMap(),
            updatedAt = System.currentTimeMillis()
        )
    }
}
