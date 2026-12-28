package com.xantygc.gastos

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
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
@Config(qualifiers = "w400dp-h900dp-xhdpi")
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

    @Test
    fun `el historial anota quien cambia cada gasto y los filtros recortan la lista`() {
        createGroup()
        addExpense("10", "Pan")
        addExpense("20", "Cine")
        compose.onNodeWithText("Cine").performClick()
        waitFor("Importe").performTextReplacement("25")
        compose.onNodeWithText("Ocio").performScrollTo().performClick()
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Luis te debe 17,50 €")

        // En la ficha del gasto aparece su historial, con el valor anterior.
        compose.onNodeWithText("Cine").performClick()
        waitFor("Ana lo cambió", substring = true)
        waitFor("Importe: 20,00 € → 25,00 €")
        waitFor("Categoría: Otros → Ocio")
        waitFor("Ana lo apuntó", substring = true)
        screenshot("8-gasto-con-historial")
        back()

        // Filtro por categoría.
        waitFor("Categoría").performClick()
        // El menú es una ventana aparte: sus opciones son lo último del árbol.
        compose.onAllNodesWithText("Ocio").onLast().performClick()
        waitFor("Cine")
        compose.onNodeWithText("Pan").assertDoesNotExist()
        screenshot("9-filtro-categoria")
        waitFor("Quitar filtros").performClick()
        waitFor("Pan")

        // Un filtro sin resultados lo dice, y el historial general lista los cambios de todos los gastos.
        waitFor("Persona").performClick()
        compose.onAllNodesWithText("Luis").onLast().performClick()
        waitFor("Cine")
        compose.onAllNodesWithText("Quitar filtros").onFirst().performClick()

        compose.onNodeWithText("Casa").performClick()
        waitFor("Historial de cambios").performClick()
        waitFor("Cine · 25,00 €")
        waitFor("Pan · 10,00 €")
        screenshot("10-historial-del-grupo")
    }

    @Test
    fun `el resumen mensual suma los gastos del mes por categoria y por persona`() {
        createGroup()
        addExpense("10", "Pan")
        addExpense("20", "Cine")
        compose.onNodeWithText("Cine").performClick()
        waitFor("Importe")
        compose.onNodeWithText("Ocio").performScrollTo().performClick()
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Luis te debe 15,00 €")

        compose.onNodeWithText("Casa").performClick()
        waitFor("Resumen mensual").performClick()
        waitFor("30,00 €")
        waitFor("2 gastos")
        waitFor("20,00 € · 67 %")
        waitFor("10,00 € · 33 %")
        waitFor("Pagó 30,00 € · le tocaban 15,00 €")
        waitFor("Pagó 0,00 € · le tocaban 15,00 €")
        screenshot("11-resumen-mensual")
    }

    @Test
    fun `un gasto se puede repetir cada mes y dejar de repetirse`() {
        createGroup()
        waitFor("Nuevo gasto").performClick()
        waitFor("Importe").performTextInput("800")
        compose.onNodeWithText("Concepto (opcional)").performTextInput("Alquiler")
        compose.onNodeWithText("Cada mes").performScrollTo().performClick()
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Luis te debe 400,00 €")

        // El primer gasto se apunta una sola vez, aunque la plantilla ya exista.
        compose.onAllNodesWithText("Alquiler").assertCountEquals(1)

        compose.onNodeWithText("Casa").performClick()
        waitFor("Gastos recurrentes").performClick()
        waitFor("Alquiler · 800,00 €")
        waitFor("Cada mes")
        waitFor("Próximo", substring = true)
        screenshot("12-gastos-recurrentes")
        compose.onNodeWithText("Dejar de repetir").performClick()
        compose.onAllNodesWithText("Dejar de repetir").onLast().performClick()
        waitFor("No has creado ningún gasto que se repita", substring = true)
    }

    @Test
    fun `el reparto por defecto se calcula con los ingresos y se aplica a los gastos nuevos`() {
        createGroup()
        compose.onNodeWithContentDescription("Editar grupo").performClick()
        waitFor("Repartir según los ingresos")

        // Con el reparto a partes iguales solo hay una serie de campos con el nombre: los ingresos.
        // El nombre de cada persona también es el texto de su campo de nombre: el de ingresos es el último.
        compose.onAllNodesWithText("Ana").onLast().performScrollTo().performTextInput("2000")
        compose.onAllNodesWithText("Luis").onLast().performScrollTo().performTextInput("1000")
        compose.onNodeWithText("Calcular porcentajes").performScrollTo().performClick()
        waitFor("66,67")
        waitFor("33,33")
        screenshot("13-reparto-por-ingresos")
        compose.onNodeWithText("Guardar").performClick()
        waitFor("Usas la app como Ana")

        addExpense("100", "Compra")
        waitFor("Luis te debe 33,33 €")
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
    private fun waitFor(text: String, substring: Boolean = false) = text.replace(" €", "\u00a0€").let { exact ->
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasText(exact, substring)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasText(exact, substring)).onFirst()
    }

    /** Guarda la pantalla en build/screenshots, para poder revisarla a ojo. */
    private fun screenshot(name: String) {
        val file = java.io.File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        compose.waitForIdle()
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
