# Instalador de APK

Una pequeña aplicación Android sin dependencias que instala cualquier APK y genera un registro completo de errores si falla la instalación.

**Idiomas:** [English](README.md) · [Español](README.es.md) · [中文](README.zh.md) · [فارسی](README.fa.md) · [Русский](README.ru.md)

## Características

- Selecciona cualquier archivo `.apk` con el selector de archivos del sistema, o abre/ comparte un APK con esta aplicación.
- Instala a través de la API oficial `PackageInstaller` de Android.
- Muestra el código de estado final de `PackageInstaller` y el mensaje del sistema.
- Registra los datos del APK: nombre de paquete, versión, min/target SDK, tamaño, ABI y huella SHA-256 de la firma.
- Compara el APK seleccionado con el paquete instalado para detectar tempranamente cambios de firma, downgrade y paquetes que faltan.
- Registra la información del dispositivo y el estado del permiso de instalación desde fuentes desconocidas.
- Permite copiar, compartir o borrar el registro de instalación.
- Seleccionador de idioma incorporado: English, español, 中文, فارسی, русский.
- El idioma predeterminado es inglés. El idioma seleccionado se guarda y se restaura en la próxima ejecución.
- Compatible con Android 8.0 (API 26) y versiones posteriores.

## Requisitos

- Android 8.0 (API 26) o superior.
- Permiso de instalación de aplicaciones desconocidas para este instalador.
- Java 17+ y Android SDK 35 para compilar desde el origen.

## Compilación

```bash
cd /home/me/Music/2

JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 \
  ./gradlew :app:assembleRelease
```

El APK de lanzamiento universal se escribe en:

```text
app/build/outputs/apk/release/app-release.apk
```

Una copia de convenio está disponible en:

```text
dist/ApkInstaller-1.0-universal.apk
```

La compilación de lanzamiento está firmada con la clave debug local, por lo que puede instalarse directamente. Antes de publicar, reemplace la configuración de firma.

## Instalación

Usando adb:

```bash
adb install -r dist/ApkInstaller-1.0-universal.apk
```

O copie el APK al teléfono y ábralo con un gestor de archivos. Android le pedirá permitir la instalación desde esta fuente la primera vez.

## Uso

1. Abra **Instalador de APK**.
2. Pulse **Elegir archivo APK** y seleccione el APK que desea instalar.
3. Si la aplicación muestra **Permitir instalación desde fuentes desconocidas**, pulse sobre él y active el permiso.
4. Pulse **Instalar** y confirme el cuadro de diálogo de instalación del sistema.
5. Revise el registro de instalación en la parte inferior de la pantalla:
   - Si la instalación tiene éxito, el registro muestra el estado final y el paquete instalado.
   - Si falla, el registro muestra el código de estado, el mensaje del sistema, la firma del APK, la versión del paquete, los datos del dispositivo y una sugerencia para obtener el registro completo del sistema.

### Cambiar el idioma

Toque el botón de idioma en la esquina superior derecha de la pantalla y elija English, Español, 中文、فارسی o русский. El cambio se aplicará de inmediato y se guardará para futuras ejecuciones. Si aún no ha seleccionado ningún idioma, se usará inglés.

## Leyendo el registro

El registro se guarda en la memoria caché de la aplicación y también se muestra en la aplicación. Use **Copiar registro** o **Compartir registro** para guardarlo o enviarlo.

Para obtener un registro completo del sistema, conecte el teléfono con adb y ejecute:

```bash
adb logcat -d -s PackageManager PackageInstaller installd > install-log.txt
```

Códigos de estado comunes:

| Código | Significado |
| --- | --- |
| `STATUS_SUCCESS (0)` | La instalación se completó correctamente. |
| `STATUS_FAILURE_BLOCKED (2)` | Bloqueado por el sistema, la política del dispositivo o el usuario. |
| `STATUS_FAILURE_ABORTED (3)` | Cancelado o finalizado de manera anómala. |
| `STATUS_FAILURE_INVALID (4)` | El APK es inválido o no compatible. |
| `STATUS_FAILURE_CONFLICT (5)` | Conflicto con el paquete instalado (por lo general, firma distinta o downgrade). |
| `STATUS_FAILURE_STORAGE (6)` | No hay suficiente espacio de almacenamiento o hay un problema de almacenamiento. |
| `STATUS_FAILURE_INCOMPATIBLE (7)` | Incompatible con este dispositivo o versión de Android. |

## Limitaciones

- Solo instala un APK. No soporta APKs split, paquetes `.apks` ni `.xapk`.
- No puede eludir las verificaciones de firma de Android. Actualizar la aplicación con una clave de firma diferente requiere desinstalar primero la versión antigua.
- No puede eludir una versión instalada más alta; Android normalmente rechaza el downgrade.
- Algunas ROMs de fabricantes añaden pasos de confirmación adicionales o limitan las instalaciones en segundo plano.
- El registro cubre el resultado del instalador y `PackageInstaller`. Los detalles a nivel del sistema aún requieren adb/logcat.

## Estructura del proyecto

```text
app/src/main/java/com/niloofar/apkinstaller/
  MainActivity.java          Interfaz de usuario, selección de APK, flujo de instalación, selector de idioma
  LocaleHelper.java          Idioma guardado y configuración de locale
  InstallLog.java            Registro en memoria/archivo y compartir
  ApkInspector.java          Especificaciones del APK y comparación con el paquete instalado
  InstallResultReceiver.java Recepción de los resultados de PackageInstaller
app/src/main/res/
  values/strings.xml         Inglés (predeterminado)
  values-zh/strings.xml      Chino simplificado
  values-fa/strings.xml      Persa
  values-ru/strings.xml      Ruso
  values-es/strings.xml      Español
  layout/activity_main.xml   Pantalla principal
```