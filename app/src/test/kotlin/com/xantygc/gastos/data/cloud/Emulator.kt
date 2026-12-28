package com.xantygc.gastos.data.cloud

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import org.junit.Assume.assumeTrue

/**
 * Emulador local de Firebase, con las reglas de verdad. `npm run test:app` en `firebase/` lo arranca;
 * sin él, las pruebas que lo usan se saltan.
 */
object Emulator {
    private const val PROJECT = "demo-clinc"
    private val firestoreHost: String? = System.getenv("FIRESTORE_EMULATOR_HOST")
    private val authHost: String? = System.getenv("FIREBASE_AUTH_EMULATOR_HOST")

    fun assumeRunning() = assumeTrue("Sin emulador de Firebase", firestoreHost != null && authHost != null)

    /** Una app de Firebase por móvil simulado, para que cada uno tenga su propia sesión. */
    fun firebase(context: Context): Pair<FirebaseAuth, FirebaseFirestore> {
        val options = FirebaseOptions.Builder()
            .setProjectId(PROJECT)
            .setApplicationId("1:1:android:1")
            .setApiKey("demo")
            .build()
        val app = FirebaseApp.initializeApp(context, options, UUID.randomUUID().toString())
        val auth = FirebaseAuth.getInstance(app).apply { useEmulator(authHost!!.host, authHost.port) }
        val firestore = FirebaseFirestore.getInstance(app).apply { useEmulator(firestoreHost!!.host, firestoreHost.port) }
        return auth to firestore
    }

    /** Lo que haría quien abre el enlace del correo de verificación. */
    fun verifyEmail(email: String) {
        val codes = get("http://$authHost/emulator/v1/projects/$PROJECT/oobCodes")
        val links = Regex(""""email":\s*"${Regex.escape(email)}".*?"oobLink":\s*"([^"]+)"""", RegexOption.DOT_MATCHES_ALL)
        get(links.findAll(codes).last().groupValues[1])
    }

    /** Lo que hay guardado de verdad en el servidor, leído como administrador y sin pasar por las reglas. */
    fun exists(path: String): Boolean {
        val url = "http://$firestoreHost/v1/projects/$PROJECT/databases/(default)/documents/$path"
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.setRequestProperty("Authorization", "Bearer owner")
        return connection.responseCode == 200
    }

    private fun get(url: String): String {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        return connection.inputStream.bufferedReader().readText()
    }

    private val String.host get() = substringBefore(':')
    private val String.port get() = substringAfter(':').toInt()
}
