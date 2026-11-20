# B-Library para Android

Lector de BeatNiz con la ilustración Astro Skull y el emblema de B-Library. Esta primera versión toma como referencia el [lector de escritorio](https://github.com/BeatNiz/b-library/tree/6882f763873be4f2669d49bb1a61e40ffc747477).

## Leer un documento

En **Mi colección**, toca **Añadir documento** y selecciona un PDF o CBZ. Toca el título importado para abrirlo. Usa **Anterior** y **Siguiente** para pasar de página y **Biblioteca** para volver. Al abrir el título de nuevo se recupera la última página mostrada.

La importación guarda una copia privada y necesita espacio libre equivalente al archivo. Elegir otra vez el mismo documento desde la misma URI recupera la entrada existente. La colección funciona sin conexión después de importar. Desinstalar la aplicación elimina las copias y el progreso.

- PDF sin contraseña mediante el motor de Android.
- CBZ mediante ZIP con páginas JPEG, PNG, WebP, GIF (imagen estática) o BMP. Los nombres se ordenan numéricamente dentro de la ruta, por ejemplo `2.png` antes de `10.png`.
- CBR/RAR, zoom manual, marcadores, búsqueda y edición de PDF quedan pendientes.

## Compilar

Con JDK 17, Android SDK Platform 35 y Build Tools 35.0.0 instalados, configura `JAVA_HOME` y `ANDROID_HOME`. Desde la raíz del repositorio ejecuta `.\gradlew.bat assembleDebug` en Windows o `./gradlew assembleDebug` en Linux/macOS. El APK de depuración queda en `app/build/outputs/apk/debug/app-debug.apk` y admite Android 6.0 (API 23) en adelante.
