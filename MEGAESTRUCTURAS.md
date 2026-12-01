# INSPECCIÓN PHOTOS MEGAESTRUCTURAS

Esta edición tiene un identificador de Android nuevo:
`ec.espol.inspeccionphotos.megaestructuras`.

El código fuente conserva el namespace Kotlin `ec.espol.inspeccionphotos`
para no duplicar ni romper los módulos existentes.

**Instalación:** Android identifica cada app por su `applicationId`, por lo
que esta edición puede instalarse al mismo tiempo que el paquete original
`ec.espol.inspeccionphotos`. La firma del APK también es verificada con
`apksigner` dentro de GitHub Actions.

**Firma de versiones futuras:** los APK de CI actuales se firman con una clave
debug. No garantiza actualizaciones sin desinstalar entre ejecuciones
diferentes. Para distribuir futuras versiones actualizables, configura una
clave de firma permanente como secreto de GitHub Actions; nunca guardes una
clave privada de firma en un repositorio público.

**Datos:** al cambiar el ID de paquete, los datos de la edición anterior no se
transfieren automáticamente. Exporta tus inspecciones a ZIP desde la app
anterior, luego importa el ZIP en Megaestructuras.

**Google Drive:** el cliente OAuth Android debe autorizar el nuevo nombre
de paquete junto con la huella SHA-1 de su certificado de firma.

Se mantiene el nombre del archivo de descarga `Inspeccion-Photos.apk` para
que el botón directo de la página web siga funcionando.
