# Inventario de dependencias · P3.3, paso 7

Grupo: LabAccess · Fecha: 4 de diciembre de 2026

Artefacto auditado: `app-release.apk` de la rama `feature/p3.3-pcp`, versión 1.0
(firma individual de práctica; el artefacto del grupo se audita de nuevo al
consolidar).

Órdenes usadas (raíz del proyecto):

```powershell
.\gradlew.bat app:dependencies --configuration releaseRuntimeClasspath > dependencias.txt
```

---

## 1. Los tres números

| Pregunta | Respuesta |
|---|---|
| Dependencias que declaramos en `app/build.gradle.kts` | **24** líneas `implementation`/`ksp`: 22 bibliotecas, la BOM de Compose y el procesador de Room (`ksp`, solo en compilación) |
| Dependencias distintas en `releaseRuntimeClasspath` | **178** módulos `grupo:nombre` distintos (la expresión regular del enunciado da 364, porque cuenta también restricciones `(c)` y el mismo módulo con versiones distintas: es un orden de magnitud, no un censo) |
| Cuántas no elegimos conscientemente | **155** (178 menos las 23 que llegan a ejecución): casi siete veces lo que decidimos nosotros |

---

## 2. Las que declaramos

Los nombres están en `app/build.gradle.kts` y las versiones en
`gradle/libs.versions.toml`. La búsqueda de versiones abiertas
(`+"`, `latest.release` o rangos) sale vacía, y el control positivo
(`head -3` del catálogo) muestra `agp = "9.4.1"`: el fichero se ha leído.

| Nombre | Versión | Fija o abierta | Para qué se usa |
|---|---|---|---|
| androidx.compose:compose-bom | 2026.02.01 | fija | Fija las versiones de Compose |
| androidx.activity:activity-compose | 1.13.0 | fija | Actividad que aloja la interfaz Compose |
| androidx.compose.material3:material3 | BOM (1.4.0) | fija por la BOM | Componentes de interfaz |
| androidx.compose.ui:ui, ui-graphics, ui-tooling-preview | BOM (1.11.2) | fija por la BOM | Interfaz |
| androidx.core:core-ktx | 1.19.1 | fija | Utilidades de AndroidX |
| androidx.lifecycle:lifecycle-runtime-ktx | 2.11.0 | fija | Ciclo de vida |
| androidx.lifecycle:lifecycle-viewmodel-compose | 2.11.0 | fija | ViewModel desde Compose |
| androidx.navigation:navigation-compose | 2.10.2 | fija | Rutas y enlace profundo `appsegura://detalle/{id}` |
| androidx.room:room-runtime, room-ktx (+ room-compiler con ksp) | 2.8.5 | fija | Base de datos local de registros |
| net.zetetic:sqlcipher-android | 4.6.1 | fija | Cifrado de la base de datos (P3.1) |
| androidx.biometric:biometric | 1.1.0 | fija | Diálogo biométrico que libera la clave (P3.1) |
| androidx.fragment:fragment-ktx | 1.8.5 | fija | Requisito de `BiometricPrompt` |
| com.squareup.retrofit2:retrofit | 2.11.0 | fija | Cliente de la API |
| com.jakewharton.retrofit:retrofit2-kotlinx-serialization-converter | 1.0.0 | fija | JSON con kotlinx.serialization |
| org.jetbrains.kotlinx:kotlinx-serialization-json | 1.11.0 | fija | Serialización del modelo |
| com.squareup.okhttp3:logging-interceptor | 4.12.0 | fija | Registro de red **solo en depuración**; en la release no se añade y R8 la elimina (0 apariciones en `mapping.txt`) |
| androidx.camera:camera-camera2, camera-lifecycle, camera-view | 1.7.0 | fija | Vista previa y análisis de fotogramas del lector QR |
| com.google.zxing:core | 3.5.4 | fija | Decodificar el QR, Java puro y sin red |

---

## 3. Las que no elegimos y conviene mirar

| Nombre | Quién la arrastra | Qué hace | Decisión |
|---|---|---|---|
| androidx.media3:media3-common 1.9.0 (y media3-container, media3-muxer) | `camera-view` → `camera-video` | Contenedores y multiplexado de vídeo. **Añade al manifiesto fusionado el permiso `ACCESS_NETWORK_STATE`** (lo dice `manifest-merger-release-report.txt`), que ningún código nuestro usa | La biblioteca se queda (la necesita `camera-view`); el permiso **se retira** con `tools:node="remove"` en nuestro manifiesto; sin él el lector sigue leyendo QR (probado en el emulador). Ver apartado 4.3 del documento |
| com.google.guava:guava 33.3.1-android | `media3-common` (y CameraX) | Biblioteca general de Google; no abre conexiones | Se queda: R8 elimina casi todo lo que no se usa |
| androidx.profileinstaller:profileinstaller 1.4.0 | Compose y AndroidX | Añade `ProfileInstallReceiver`, el único receptor **exportado** del manifiesto fusionado | Se queda: está protegido por el permiso `android.permission.DUMP`, que solo tiene el shell (adb) y el sistema |
| com.squareup.okhttp3:okhttp 4.12.0 | Retrofit (pide la 3.14.9) y logging-interceptor | Pila HTTP | Se queda: es el cliente de red. La subida de 3.14.9 a 4.12.0 la decide Gradle, no nosotros |

---

## 4. Una frase para el documento de diseño

> La aplicación declara 24 dependencias y en el artefacto de publicación se
> resuelven 178 módulos distintos. Todas con versión fija. Las que no elegimos
> directamente son 155, y la que nos ha hecho mirar dos veces es
> `androidx.media3:media3-common`, porque entra con el lector QR a través de
> `camera-view` → `camera-video` y añadía el permiso `ACCESS_NETWORK_STATE` sin
> que ninguna línea nuestra lo usara. Lo hemos retirado del manifiesto.
