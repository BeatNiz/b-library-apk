# B-Library para Android

Port nativo de la biblioteca y los talleres de BeatNiz para teléfonos y tabletas. Referencia de escritorio: [B-Library, commit 6882f76](https://github.com/BeatNiz/b-library/tree/6882f763873be4f2669d49bb1a61e40ffc747477). La ilustración, el emblema Astro Skull, el prisma y las tres fuentes del taller proceden del proyecto original.

## Biblioteca y lector

Pulsa **Añadir** para elegir uno o varios PDF, CBZ o CBR con el selector de Android. **Más → Importar carpeta** recorre sus subcarpetas. Cada libro tiene una copia privada disponible sin conexión. Un CBR se descomprime durante la importación y se guarda internamente como ZIP para acceder a sus páginas en orden natural. Para un PDF protegido, selecciona el archivo individualmente e introduce la contraseña. La copia de lectura privada queda descifrada.

Toca una portada o una fila para leer. Desliza para pasar de página, pellizca para ampliar y arrastra la página ampliada para desplazarte. El contador permite ir a una página. **Opciones** incluye miniaturas, ajuste al ancho, pantalla completa, páginas dobles, sentido manga y escenas con nombre y etiquetas. Toca la página para salir de pantalla completa. Las preferencias de sentido, pliego y progreso se guardan por libro.

Mantén pulsado un título para editar su ficha, favorito y estado, localizar el original o retirar su copia privada. **Colección** combina filtros de formato, carpeta y estado con la búsqueda. **Más** reúne el historial, la gestión múltiple, las carpetas, el orden de tomos y las vistas de lista y portadas. En una serie, la última página permite continuar con el siguiente tomo.

El listado de la colección se exporta en UTF-8 con vista previa y selección de campos. La copia de metadatos `.blibrary` se guarda en el esquema v4 del escritorio y se pueden importar los esquemas v1 a v4. Android permite combinar fichas o reemplazar el catálogo. Los documentos se transfieren por separado. Los títulos sin coincidencia quedan disponibles para vinculación manual.

**Centralizar archivos** exporta copias o mueve los originales vinculados a una carpeta autorizada por el usuario. Al mover, se compara el SHA-256 de cada copia antes de pedir al proveedor la eliminación del original. Los movimientos pendientes se registran para poder reintentarlos tras una interrupción sin duplicar la copia verificada. Si el archivo ya está en la carpeta elegida, se conserva allí. El acceso concedido por el proveedor de documentos determina si permite mover o borrar. La biblioteca conserva su propia copia de lectura.

## Talleres

- **HT · Taller de rotulación** permite cubrir áreas, dibujar con pincel, tomar color, rotular y editar o quitar capas. Incluye Comic Neue, Bangers y Kalam y admite fuentes TTF/OTF. Guarda y abre proyectos `.bht` v1 asociados al libro abierto. Exporta CBZ con las ediciones aplicadas y conserva las imágenes originales de las páginas de cómic sin editar.
- **Editor PDF** permite consultar el índice, buscar texto, copiar texto de página o selección, añadir notas y resaltados, quitar anotaciones, girar, mover y eliminar páginas. Trabaja sobre un borrador privado y guarda una copia PDF mediante el selector. La impresión usa el servicio Android y admite intervalos. En Android 15 o superior, la búsqueda permite recorrer las coincidencias y resaltarlas. En versiones anteriores se navega por las páginas que contienen el texto. La búsqueda y la copia requieren una capa de texto.
- **Conversor de imágenes** reúne selecciones de imágenes y carpetas, con opción de recorrer subcarpetas. Permite reordenar, retirar y exportar a PDF, CBZ o CBR. Los CBR de salida usan RAR5 en modo almacenamiento. Las imágenes de cómic compatibles conservan sus datos originales. PDF y conversiones a PNG usan una resolución de trabajo limitada para controlar la memoria. AVIF depende del decodificador de la versión de Android.

## Compilar y probar

Se requieren JDK 17, Android SDK Platform 35 y Build Tools 35.0.0. La aplicación declara Android 6.0 (API 23) como mínimo. Configura `JAVA_HOME` y `ANDROID_HOME`. Gradle descarga las dependencias de Google, Maven Central y el módulo TIFF de JitPack.

```powershell
.\gradlew.bat assembleDebug lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

Las pruebas instrumentadas deben ejecutarse en un emulador de prueba. Si hay varios dispositivos, establece `ANDROID_SERIAL` al del emulador. El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`. Para instalar una actualización sin borrar los datos, ejecuta `adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk`.

El proyecto utiliza [libarchive para Android](https://github.com/zhanghai/libarchive-android), [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) y [TiffDecoder](https://github.com/T8RIN/TiffDecoder). Las licencias OFL de las fuentes se incluyen con los archivos en `app/src/main/assets/fonts`.
