package es.uma.seguridad.labaccess.datos

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import es.uma.seguridad.labaccess.BuildConfig
import es.uma.seguridad.labaccess.modelo.*
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.http.*
import java.util.concurrent.TimeUnit

/* ==========================================================================
   EL ACCESO AL BACKEND
   Teoría: sesión 2.5.5 (red), 2.4.5 (corrutinas) y 3.5 (tránsito seguro).
   Responsable: Eduardo Jiliberto Cañizal (comunicación con API remota).

   [P3.2 / P3.3] Toda la comunicación va por HTTPS a 10.0.2.2:8080 con el
   tráfico en claro prohibido y la clave pública del servidor anclada en
   res/xml/network_security_config.xml.
   ========================================================================== */

/**
 * La interfaz describe la API: una función por endpoint. Retrofit genera en
 * tiempo de ejecución la clase que hace las peticiones de verdad, así que aquí
 * no hay ni una línea de código de red.
 *
 * Todas son `suspend`, de modo que sólo pueden llamarse desde una corrutina y
 * nunca bloquean el hilo de la interfaz.
 */
interface ApiServicio {

    /** El cuerpo se serializa a JSON a partir de la clase de datos. */
    @POST("api/login")
    suspend fun login(@Body peticion: PeticionLogin): RespuestaLogin

    /**
     * La cabecera de autorización viaja como parámetro: quien llame tiene que
     * componer el valor "Bearer <token>". Lo hace el Repositorio.
     */
    @GET("api/elementos")
    suspend fun registros(@Header("Authorization") autorizacion: String): RespuestaRegistros

    @GET("api/elementos/{id}")
    suspend fun registro(
        @Header("Authorization") autorizacion: String,
        @Path("id") id: Int
    ): RegistroAcceso

    @GET("api/perfil")
    suspend fun perfil(@Header("Authorization") autorizacion: String): Perfil

    /* Fichaje con QR (contrato común, docs/plan_fichaje_qr.md). */

    /** 200 con el empleado, 404 si el código no existe, 401 sin sesión. */
    @GET("api/empleados/{codigo}")
    suspend fun empleado(
        @Header("Authorization") autorizacion: String,
        @Path("codigo") codigo: String
    ): Empleado

    /** 201 con el fichaje, 404 si no existe, 403 si no está autorizado, 401 sin sesión. */
    @POST("api/fichajes")
    suspend fun fichar(
        @Header("Authorization") autorizacion: String,
        @Body peticion: PeticionFichaje
    ): Fichaje
}

object ClienteRed {

    /**
     * Dirección del backend.
     *
     * [P3.2 · 6.1] La misma en depuración y en publicación: 10.0.2.2 es el
     * alias con el que el emulador llega a su anfitrión. Es fija porque va
     * compilada en el APK y quien lo audite no puede cambiarla. El certificado
     * del backend incluye 10.0.2.2 y la política de red ancla su clave.
     *
     * No es un secreto: se recupera decompilando el APK (P2.1).
     */
    const val BASE_URL = "https://10.0.2.2:8080/"

    private const val TIMEOUT_CONEXION_SEG = 10L
    private const val TIMEOUT_LECTURA_SEG = 15L
    private const val TIMEOUT_ESCRITURA_SEG = 15L

    /** Una por proceso: OkHttp reutiliza sus conexiones TLS entre giros de pantalla. */
    private val instancia: ApiServicio by lazy { construir() }

    fun crear(): ApiServicio = instancia

    private fun construir(): ApiServicio {
        /*
         * [P3.1 · paso 2c / P3.3 · paso 5b] En depuración el interceptor usa
         * Level.BASIC (método, URL, código y tamaño; nunca cuerpos ni la
         * cabecera Authorization). En publicación ni siquiera se añade: al
         * depender de BuildConfig.DEBUG, R8 elimina la clase del artefacto.
         */
        val constructor = OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_CONEXION_SEG, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_LECTURA_SEG, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_ESCRITURA_SEG, TimeUnit.SECONDS)

        if (BuildConfig.DEBUG) {
            constructor.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                }
            )
        }

        /*
         * El cliente HTTP se construye UNA VEZ y lo hereda toda la aplicación.
         * La política TLS y el anclaje de clave pública los aplica Android a
         * partir de res/xml/network_security_config.xml (sin TrustManager propio).
         */
        val cliente = constructor.build()

        /*
         * ignoreUnknownKeys = true evita que la aplicación se caiga si el
         * servidor añade un campo que nosotros no conocemos.
         * encodeDefaults = true mantiene explícito «hora_local: null» en
         * POST /api/fichajes tal como exige el contrato.
         */
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(cliente)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ApiServicio::class.java)
    }
}
