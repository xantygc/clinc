package com.xantygc.gastos

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.xantygc.gastos.data.cloud.Emulator
import com.xantygc.gastos.data.cloud.Phone
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.SplitRule
import java.io.File
import java.util.UUID
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La app con el emulador de Firebase en lugar del proyecto real. */
class EmulatorApplication : GastosApplication() {
    override fun firebase() = Emulator.firebase(this)
}

/** Una persona usa la app en pantalla y la otra desde otro móvil; las une el emulador de Firebase. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp-xhdpi", application = EmulatorApplication::class)
class CloudFlowTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    // Sin emulador hay que saltarse la prueba antes de abrir la app.
    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule { base, _ ->
            object : Statement() {
                override fun evaluate() {
                    Emulator.assumeRunning()
                    base.evaluate()
                }
            }
        }
        .around(compose)

    private val email = "${UUID.randomUUID()}@example.com"
    private var other: Phone? = null

    @After
    fun tearDown() {
        other?.close()
    }

    @Test
    fun `ana invita, luis entra desde su movil y ana confirma su pago`() {
        // Sin cuenta se empieza solo en este móvil; la cuenta se crea al compartir.
        waitFor("Continuar sin cuenta").performClick()
        waitFor("Crear grupo").performClick()
        waitFor("Nombre del grupo").performTextInput("Casa")
        compose.onNodeWithText("Tu nombre").performTextInput("Ana")
        compose.onNodeWithText("Nombre").performTextInput("Luis")
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Nuevo gasto").performClick()
        waitFor("Importe").performTextInput("43,21")
        compose.onNodeWithText("Concepto (opcional)").performTextInput("Compra semanal")
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Compra semanal")
        screenshot("1-inicio-sin-compartir")

        waitFor("Invita a los demás para que apunten gastos desde su móvil").performClick()
        signUp()
        waitFor("Aún no ha entrado")
        compose.onNodeWithContentDescription("Invitar a Luis").performClick()
        val code = waitFor("Código para Luis").let {
            val texts = compose.onAllNodes(hasText("-", substring = true)).fetchSemanticsNodes()
                .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") }
            texts.first { text -> text.matches(Regex("[A-Z2-9]{4}-[A-Z2-9]{4}")) }
        }
        screenshot("3-invitacion")

        val app = compose.activity.application as GastosApplication
        val luisPhone = background {
            val group = app.groupRepository.groups.first().single()
            Phone(group.id).also { other = it }.apply {
                signUpAndStart()
                join(cloud.groups.findInvitation(code.replace("-", "")))
                awaitLedger { it.expenses.size == 1 }
                val (anaId, luisId) = group.members.map { it.id }
                ledgers.save(group.id, expense("gasto-luis", 1000, luisId, SplitRule.Equal(setOf(anaId, luisId))))
                val payment = Settlement("pago-luis", luisId, anaId, ledger().balances.getValue(anaId), today, luisId)
                ledgers.save(group.id, payment)
            }
        }
        waitFor("Ya está en el grupo")
        compose.onNodeWithText("Código para Luis").assertDoesNotExist()
        screenshot("4-luis-ha-entrado")
        compose.onNodeWithContentDescription("Volver").performClick()

        waitFor("Luis dice que te ha pagado 16,60 €")
        waitFor("Luis te debe 16,60 €")
        screenshot("5-confirmar-pago")
        compose.onNodeWithText("Usas la app como Ana").assertDoesNotExist()
        compose.onNodeWithText("Confirmar").performClick()
        waitFor("Estáis en paz")
        val balances = background {
            luisPhone.awaitLedger { ledger -> ledger.settlements.single().status is Settlement.Status.Confirmed }.balances
        }
        assertEquals(setOf(0L), balances.values.map { it.value }.toSet())
    }

    @Test
    fun `luis se une con el codigo que le manda ana`() {
        val group = couple.copy(id = UUID.randomUUID().toString())
        val invitation = background {
            Phone(group.id).also { other = it }.run {
                signUpAndStart()
                groups.save(group)
                ledgers.save(group.id, expense(UUID.randomUUID().toString(), 3000, ana, SplitRule.Equal(setOf(ana, luis))))
                invite(luis)
            }
        }
        // Lo primero que se ve es la entrada, con el logotipo; se crea la cuenta ahí.
        waitFor("Bienvenido a Clinc!")
        compose.onNodeWithContentDescription("Logotipo", substring = true).assertExists()
        screenshot("0-entrada")
        signUp()
        waitFor("Tengo una invitación").performClick()
        waitFor("Código de invitación").performTextInput("nohayotr")
        compose.onNodeWithText("Buscar invitación").performClick()
        waitFor("No hay ninguna invitación con ese código. Revísalo o pide otro.")
        val typed = invitation.code.lowercase().chunked(4).joinToString("-")
        compose.onNodeWithText("Código de invitación").performTextReplacement(typed)
        compose.onNodeWithText("Buscar invitación").performClick()
        waitFor("Ana te invita a «Casa»")
        screenshot("6-unirse")
        compose.onNodeWithText("Unirme").performClick()
        waitFor("Debes 15,00 € a Ana")
        screenshot("7-inicio-de-luis")
    }

    private fun signUp() {
        waitFor("No tengo cuenta").performClick()
        waitFor("Correo").performTextInput(email)
        compose.onNodeWithText("Contraseña (8 caracteres o más)").performTextInput(Phone.PASSWORD)
        screenshot("2-crear-cuenta")
        compose.onNodeWithText("Crear mi cuenta").performScrollTo().performClick()
        waitFor("Confirma tu correo")
        clickWhenEnabled("Ya lo he confirmado")
        waitFor("Todavía no consta como confirmado")
        Emulator.verifyEmail(email)
        clickWhenEnabled("Ya lo he confirmado")
    }

    /** Los botones se desactivan mientras hay una petición en marcha. */
    private fun clickWhenEnabled(text: String) {
        compose.waitUntil("se activa «$text»", timeoutMillis = 20_000) {
            compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).performClick()
    }

    /** Hace algo desde el otro móvil sin parar la pantalla de este. */
    private fun <T> background(action: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.Default).async { action() }
        // Firebase responde en el hilo principal, que hay que ir vaciando mientras se espera.
        compose.waitUntil(timeoutMillis = 30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            result.isCompleted
        }
        @Suppress("OPT_IN_USAGE")
        return result.getCompleted()
    }

    private fun waitFor(text: String) = text.replace(" €", "\u00a0€").let { exact ->
        compose.waitUntil("aparece «$text»", timeoutMillis = 20_000) {
            compose.onAllNodes(hasText(exact)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(exact)
    }

    /** Guarda la pantalla en build/screenshots, para poder revisarla a ojo. */
    private fun screenshot(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        compose.waitForIdle()
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
