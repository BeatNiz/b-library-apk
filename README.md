# B-Library para Android

Port nativo de la biblioteca y los talleres de BeatNiz para teléfonos y tabletas. Referencia de escritorio: [B-Library, commit 6882f76](https://github.com/BeatNiz/b-library/tree/6882f763873be4f2669d49bb1a61e40ffc747477). La ilustración, el emblema Astro Skull, el prisma y las tres fuentes del taller proceden del proyecto original.

## Cuatro ediciones 0.7.5

Las cuatro ediciones comparten todas las funciones. **Completa** conserva `com.beatniz.blibrary`, la firma y los datos de la instalación existente; usa Astro Skull por defecto, Pink Floyd opcional y excluye Puebla FC. **Astro Skull** pasa a un paquete independiente `com.beatniz.blibrary.astro`. Pink Floyd (`.pinkfloyd`) y Puebla FC (`.puebla`) mantienen sus paquetes. Las cuatro pueden coexistir y cada paquete tiene su biblioteca privada. La compilación interna de Completa se llama `complete`; para actualizar la app base se debe elegir este flavor.

**0.7.4:** **Más → Organizar libros → Centralizar archivos…** permite elegir una ubicación con el selector de Android. Después, el diálogo nativo **Centralizar aquí** ofrece CBR, CBZ y PDF con casillas independientes y recuentos. **Centralizar** mueve únicamente los originales de los formatos marcados a una carpeta **B-Library**, que se crea o reutiliza en la ubicación elegida. Conserva las subcarpetas de la biblioteca y respeta la selección de títulos o carpeta activa. Si eliges directamente una carpeta llamada B-Library, se utiliza sin crear otra dentro. **Exportar copias** mantiene la alternativa de copiar sin mover originales. No se busca ni mueve contenido ajeno a la biblioteca.

El APK base `B-Library-Completa-0.7.5.apk` reúne todas las funciones y los seis idiomas con **Astro Skull por defecto** y **Pink Floyd** como alternativa en **Más → Ajustes → Apariencia**. Puebla FC queda excluido de esta versión completa, incluso si se había seleccionado en una versión anterior. El paquete `com.beatniz.blibrary` y la firma se mantienen para actualizar conservando la biblioteca. Para generar únicamente este APK firmado: `./tools/build_release.ps1 -Editions complete`.

## Ediciones anteriores

**0.7.2** corrige el banner Astro Skull: muestra la ilustración completa con altura proporcional y un máximo de 160 dp en tabletas, sin recortar el rostro.

**0.7.1** añade **Puebla FC**, con el escudo y la franja azul y blanca del escritorio, superficies azules y diálogos propios. Usa el paquete independiente `com.beatniz.blibrary.puebla`. Astro Skull, Pink Floyd y Puebla FC comparten todas las funciones y los seis idiomas, pueden instalarse juntas y mantienen bibliotecas privadas independientes. Las tres apariencias también están disponibles en Ajustes. Los SVG originales se conservan en `tools/assets/puebla`; `python tools/render_puebla_assets.py` reproduce sus PNG con PySide6. Validación: `verification/editions-0.7.1.txt`.

Actualización **0.6.0**: enlace a BeatNiz discreto, sin fondo sólido, con área táctil de 48 dp. **Más → Ajustes → Idioma** permite elegir Español (México), English (UK), Português (Brasil), 日本語, 简体中文 y Русский. El cambio es inmediato y se guarda por edición; no modifica nombres, notas, etiquetas ni los valores internos del catálogo. Los 390 mensajes de biblioteca, lector, talleres, diálogos y errores propios usan recursos Android. Los selectores, proveedores externos y la impresión del sistema siguen el idioma de Android. La fecha de finalización se presenta según el idioma elegido. Validación y firma: `verification/release-0.6.0.txt`.

Actualización **0.5.0**: biblioteca con accesos a Todos, Favoritos, En lectura e Historial; tarjeta de continuación; búsqueda con borrado; menús agrupados en Más; Talleres con elección de documento; botón visible de gestión por título y estados vacíos con acciones. El lector incorpora accesos rápidos y una barra de herramienta activa con Listo. La cabecera se compacta en horizontal y los controles táctiles miden al menos 48 dp. Validación: `verification/ui-0.5.0.txt`.

Actualización **0.4.0**: grosor de pincel de 1–512 píxeles, vista previa del trazo y recuadro, edición de texto al tocarlo, zoom numérico (25–1200 %) conservado entre páginas, desactivación de herramientas y atajos de teclado adicionales. Un pellizco con una herramienta activa amplía sin guardar marcas accidentales. La comprobación final se registra en `verification/parity-0.4.0.txt`.

Actualización **0.3.1**: menús, formularios, confirmaciones y progreso con superficies, emblema y tipografía de la edición activa. Los avisos breves aparecen dentro de la app, se pueden cerrar y respetan el tiempo de lectura de accesibilidad. El selector de documentos y la impresión conservan la interfaz del sistema Android.

**Astro Skull** conserva el paquete `com.beatniz.blibrary` y puede actualizar la instalación anterior. **Pink Floyd** usa `com.beatniz.blibrary.pinkfloyd`, un icono propio basado en el SVG del escritorio, la ilustración del prisma, superficies negras y de grafito, controles grises y título serif. Ambas comparten todas las clases funcionales y se pueden instalar juntas. Cada paquete tiene su colección privada; los documentos y las copias `.blibrary` permiten transferirla. El selector de apariencia sigue disponible en ambas ediciones.

La comprobación de autoría verifica el texto y destino de BeatNiz mediante SHA-256. En Android, la firma APK cumple el papel de identidad del paquete; las propiedades del ejecutable PE de Windows no se trasladan.

## Biblioteca y lector

Pulsa **Añadir** para elegir uno o varios PDF, CBZ o CBR con el selector de Android. **Más → Importar y respaldar → Importar carpeta** recorre sus subcarpetas. Cada libro tiene una copia privada disponible sin conexión. Un CBR se descomprime durante la importación y se guarda internamente como ZIP para acceder a sus páginas en orden natural. Para un PDF protegido, selecciona el archivo individualmente e introduce la contraseña. La copia de lectura privada queda descifrada.

Toca una portada o una fila para leer. Desliza para pasar de página, pellizca para ampliar y arrastra la página ampliada para desplazarte. El contador permite ir a una página. **Opciones** incluye miniaturas, ajuste al ancho, pantalla completa, páginas dobles, sentido manga y escenas con nombre y etiquetas. Toca la página para salir de pantalla completa. Las preferencias de sentido, pliego y progreso se guardan por libro.

Mantén pulsado un título para editar su ficha, favorito y estado, localizar el original o retirar su copia privada. **Filtros** combina filtros de formato, carpeta y estado con la búsqueda. **Más** agrupa organización, respaldos y ajustes. **Talleres** abre la rotulación, el editor PDF y el conversor. En una serie, la última página permite continuar con el siguiente tomo.

**Vista de biblioteca → Detalles** muestra la ficha, formato, página, fecha de finalización y ubicación en columnas desplazables. **Columnas…** guarda los campos visibles. La ficha permite cambiar también la página de reanudación y el estado. **Marcas de carpetas** recuerda el alcance de favoritos y leído. Renombrar una carpeta conserva su jerarquía, marcas y fechas. Solo se pueden eliminar carpetas virtuales vacías.

**Seleccionar varios** permite marcar, agrupar, retirar copias, mover originales o borrar los originales elegidos. Android no proporciona una Papelera universal para todos los proveedores de documentos: la confirmación advierte que el borrado puede ser definitivo y la copia privada sigue disponible. La gestión de escenas e historial admite selección múltiple; retirar una lectura del historial conserva su página.

El listado de la colección se exporta en UTF-8 con vista previa y selección de campos. La copia de metadatos `.blibrary` se guarda en el esquema v4 del escritorio y se pueden importar los esquemas v1 a v4. Android permite combinar fichas o reemplazar el catálogo. Los documentos se transfieren por separado. Los títulos sin coincidencia quedan disponibles para vinculación manual.

**Centralizar archivos** exporta copias o mueve los originales vinculados a una carpeta autorizada por el usuario. Al mover, se compara el SHA-256 de cada copia antes de pedir al proveedor la eliminación del original. Los movimientos pendientes se registran para poder reintentarlos tras una interrupción sin duplicar la copia verificada. Si el archivo ya está en la carpeta elegida, se conserva allí. El acceso concedido por el proveedor de documentos determina si permite mover o borrar. La biblioteca conserva su propia copia de lectura.

## Talleres

- **HT · Taller de rotulación** permite cubrir áreas, dibujar con pincel, tomar color, rotular y editar o quitar capas. Incluye Comic Neue, Bangers y Kalam y admite fuentes TTF/OTF. Guarda y abre proyectos `.bht` v1 asociados al libro abierto. Exporta CBZ con las ediciones aplicadas y conserva las imágenes originales de las páginas de cómic sin editar.
- **Editor PDF** permite consultar el índice, buscar texto, copiar texto de página o selección, añadir notas y resaltados, quitar anotaciones, girar, mover y eliminar páginas. Trabaja sobre un borrador privado y guarda una copia PDF mediante el selector. La impresión usa el servicio Android y admite intervalos. En Android 15 o superior, la búsqueda permite recorrer las coincidencias y resaltarlas. En versiones anteriores se navega por las páginas que contienen el texto. La búsqueda y la copia requieren una capa de texto.
- **Conversor de imágenes** reúne selecciones de imágenes y carpetas, con opción de recorrer subcarpetas. Permite reordenar, retirar y exportar a PDF, CBZ o CBR. Los CBR de salida usan RAR5 en modo almacenamiento. Las imágenes de cómic compatibles conservan sus datos originales. PDF y conversiones a PNG usan una resolución de trabajo limitada para controlar la memoria. AVIF depende del decodificador de la versión de Android.

El taller recuerda fuente, tamaño y tinta y dispone de deshacer y rehacer hasta 50 cambios por documento durante la sesión, incluyendo modificaciones y eliminaciones de capas. Los proyectos se validan antes de aplicarse. La exportación y la centralización se pueden cancelar; los archivos ya completados se conservan y se retira la salida incompleta. Los formatos `.blibrary`, `.bht`, `.cbz` y `.cbr` anuncian su tipo al selector para evitar que Android añada extensiones como `.json`.

## Revisión de equivalencia

[La matriz de 57 funciones](verification/parity.csv) relaciona las funciones del escritorio con su implementación Android, pruebas y adaptaciones. La revisión combina las 43 pruebas aprobadas del escritorio de referencia, 28 pruebas instrumentadas por edición (incluido el recorrido de los seis idiomas), recorridos con el selector real de Android y apertura de los archivos generados. Los `.blibrary` y `.bht` producidos por Android también se validan con `read_backup` y `read_project` del escritorio. Las muestras v1–v4 de las pruebas proceden de su exportador. [El registro de resultados](verification/parity-0.4.0.txt) recoge el entorno, las comprobaciones y su alcance.

La batería Android cubre importación, biblioteca, filtros, carpetas, selección, lectura, escenas, historial, rotulación, edición PDF, conversión, respaldos, impresión PDF y recuperación de movimientos interrumpidos. Se comprueban los documentos reabiertos, el contenido, los píxeles, la orientación, las fuentes, las páginas y los metadatos. `AuditTest` solo admite un emulador desechable y limpia su catálogo de prueba; no debe ejecutarse sobre una colección personal.

La validación de 0.3.0 se realiza en un emulador Android 16. La impresión mediante **Guardar como PDF** y los movimientos reales de ida y vuelta también fueron comprobados en el Samsung con 0.2.1; el adaptador de impresión se mantiene. Sigue pendiente una prueba con impresora física. No se declara validación de todas las versiones Android admitidas ni de todos los proveedores externos. En Android anterior a 15, la búsqueda PDF navega por páginas coincidentes; AVIF depende del sistema. El selector de Android y la importación `.blibrary` sustituyen arrastrar desde Explorer y migrar automáticamente el perfil local de B-Reader.

## Compilar y probar

Se requieren JDK 17, Android SDK Platform 35 y Build Tools 35.0.0. La aplicación declara Android 6.0 (API 23) como mínimo. Configura `JAVA_HOME` y `ANDROID_HOME`. Gradle descarga las dependencias de Google, Maven Central y el módulo TIFF de JitPack.

```powershell
.\gradlew.bat assembleCompleteDebug lintCompleteDebug assembleAstroDebug assemblePinkFloydDebug assemblePueblaDebug lintAstroDebug lintPinkFloydDebug lintPueblaDebug
.\gradlew.bat assembleCompleteDebugAndroidTest assembleAstroDebugAndroidTest assemblePinkFloydDebugAndroidTest assemblePueblaDebugAndroidTest
.\gradlew.bat connectedCompleteDebugAndroidTest connectedAstroDebugAndroidTest connectedPinkFloydDebugAndroidTest connectedPueblaDebugAndroidTest
```

Las pruebas instrumentadas deben ejecutarse en un emulador de prueba. Si hay varios dispositivos, establece `ANDROID_SERIAL` al del emulador. Los APK se generan en `app/build/outputs/apk/astro/debug/app-astro-debug.apk` y `app/build/outputs/apk/pinkFloyd/debug/app-pinkFloyd-debug.apk`. Para actualizar sin borrar datos, utiliza `adb -s SERIAL install -r RUTA_APK`. Estos APK son compilaciones de depuración para el emulador; la distribución al teléfono se genera con el procedimiento de release siguiente.

El proyecto utiliza [libarchive para Android](https://github.com/zhanghai/libarchive-android), [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) y [TiffDecoder](https://github.com/T8RIN/TiffDecoder). Las licencias OFL de las fuentes se incluyen con los archivos en `app/src/main/assets/fonts`.

## Firmar las versiones de distribución

Ejecuta `./tools/build_release.ps1` con JDK 17 y el SDK configurados. Genera las cuatro variantes release sin `debuggable`, las alinea a 16 KB, las firma y verifica. Las salidas quedan en `work/release/`: `B-Library-Completa-0.7.5.apk`, `B-Library-Astro-Skull-0.7.5.apk`, `B-Library-Pink-Floyd-0.7.5.apk` y `B-Library-Puebla-FC-0.7.5.apk`. El script acepta `-SigningDirectory` y `-OutputDirectory` y no elimina otras entregas automáticamente.

La clave de producción reside fuera de Git, en `%USERPROFILE%\.android\b-library-release` (`release.p12`, `store.pass`, `release.lineage`). Guarda una copia privada de esos tres archivos y de la clave heredada `%USERPROFILE%\.android\debug.keystore`; son necesarios para las futuras actualizaciones. La contraseña se pasa a las herramientas mediante una variable de entorno temporal y no se registra. No se regeneran claves en cada compilación.

La [rotación de firma de Android](https://developer.android.com/tools/apksigner) permite actualizar las instalaciones existentes con `adb install -r`, conservando el paquete, UID y datos. Android 9 o posterior usa el certificado de producción; Android 6–8 conserva el firmante anterior por compatibilidad con sus esquemas de firma. Una release no permite `run-as`. No se debe desinstalar la app para sustituir una compilación debug ni intentar instalar después un debug firmado solo con la clave antigua sobre la release.

Para mantener las traducciones, edita `app/src/main/res/values*/strings.xml`. Usa `python tools/check_i18n.py --generate` al añadir mensajes y `python tools/check_i18n.py` para comprobar cobertura y argumentos. Los identificadores y valores persistidos en español se traducen únicamente al mostrarlos. Las excepciones propias conservan el mensaje y los argumentos por separado para no traducir accidentalmente nombres de archivos.

## Estabilidad y seguridad en 0.6.1

La revisión incorpora límites de entrada y JSON, presupuestos de streams PDF, descarte de cargas obsoletas y decodificación TIFF/CBR en un servicio aislado. Las dependencias Bouncy Castle se resuelven a 1.87. [El informe](verification/security-2026-11-21.txt) detalla pruebas y límites: siguen pendientes la sustitución de los decodificadores nativos antiguos y mayor aislamiento de PDF. Los resultados de la revisión no equivalen a una certificación de seguridad.

## Novedades 0.7.0

El editor PDF permite insertar páginas de otro PDF de la biblioteca, añadir páginas en blanco y exportar selecciones como `1,3-5` conservando el texto. El taller exporta CBZ o CBR. [La revisión del escritorio](verification/desktop-update-0.7.0.txt) explica las adaptaciones y las novedades que quedan pendientes.
