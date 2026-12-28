package com.xantygc.gastos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Recorre la app de verdad, con su base de datos, como lo harían dos personas con el mismo móvil. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class AppFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `crear grupo, apuntar gasto, liquidar y confirmar`() {
        createGroup()
        waitFor("Estáis en paz")

        addExpense("43,21", "Compra semanal")
        waitFor("Luis te debe 21,60 €")
        waitFor("Tu parte: 21,61 €").assertIsDisplayed()

        // Luis registra el pago: el saldo no cambia hasta que Ana lo confirma.
        actAs(from = "Ana", to = "Luis")
        waitFor("Debes 21,60 € a Ana").performClick()
        waitFor("Liquidar").performClick()
        waitFor("He pagado yo")
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Pendiente de que lo confirme Ana")
        waitFor("Debe 21,60 €").assertIsDisplayed()
        compose.onNodeWithText("Confirmar").assertDoesNotExist()

        back()
        actAs(from = "Luis", to = "Ana")
        waitFor("Luis dice que te ha pagado 21,60 €")
        compose.onNodeWithText("Confirmar").performClick()
        waitFor("Estáis en paz")
    }

    @Test
    fun `editar y borrar un gasto recalcula el saldo`() {
        createGroup()
        addExpense("10", "Pan")
        waitFor("Luis te debe 5,00 €")

        compose.onNodeWithText("Pan").performClick()
        waitFor("Importe").performTextReplacement("30")
        compose.onNodeWithText("Porcentajes").performScrollTo().performClick()
        compose.onAllNodesWithText("Luis")[1].performScrollTo().performTextReplacement("60")
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Luis te debe 18,00 €")

        compose.onNodeWithText("Pan").performClick()
        waitFor("Borrar gasto").performScrollTo().performClick()
        waitFor("Borrar").performClick()
        waitFor("Estáis en paz")
        compose.onNodeWithText("Pan").assertDoesNotExist()
    }

    @Test
    fun `un pago rechazado no cambia el saldo y conserva el motivo`() {
        createGroup()
        addExpense("10", "Pan")
        waitFor("Luis te debe 5,00 €").performClick()
        waitFor("Liquidar").performClick()
        waitFor("Me han pagado")
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Pendiente de que lo confirme Luis")

        back()
        actAs(from = "Ana", to = "Luis")
        waitFor("Ana dice que le has pagado 5,00 €")
        compose.onNodeWithText("Rechazar").performClick()
        waitFor("Motivo (opcional)").performTextInput("Aún no")
        compose.onNodeWithText("Rechazar el pago").performClick()

        waitFor("Debes 5,00 € a Ana").performClick()
        waitFor("Rechazado por Luis: Aún no")
    }

    private fun createGroup() {
        waitFor("Crear grupo").performClick()
        waitFor("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Nombre del grupo").performTextInput("Casa")
        compose.onNodeWithText("Tu nombre").performTextInput("Ana")
        compose.onNodeWithText("Nombre").performTextInput("Luis")
        compose.onNodeWithText("Guardar").assertIsEnabled().performClick()
        waitFor("Usas la app como Ana")
    }

    private fun addExpense(amount: String, description: String) {
        waitFor("Nuevo gasto").performClick()
        waitFor("Importe").performTextInput(amount)
        compose.onNodeWithText("Concepto (opcional)").performTextInput(description)
        compose.onNodeWithText("Guardar").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasText("Guardar")).fetchSemanticsNodes().isEmpty()
        }
        waitFor(description)
    }

    private fun actAs(from: String, to: String) {
        waitFor("Usas la app como $from").performClick()
        waitFor(to).performClick()
        waitFor("Usas la app como $to")
    }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    /** Los importes llevan un espacio que no se parte; aquí se escriben con uno normal. */
    private fun waitFor(text: String) = text.replace(" €", "\u00a0€").let { exact ->
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasText(exact)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(exact)
    }
}
