package com.xantygc.gastos.ui.expense

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.xantygc.gastos.ana
import com.xantygc.gastos.couple
import com.xantygc.gastos.current
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Ticket
import com.xantygc.gastos.domain.TicketItem
import com.xantygc.gastos.luis
import com.xantygc.gastos.today
import com.xantygc.gastos.ui.theme.GastosTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1200dp-xhdpi")
class ItemsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val ticket = Ticket(
        amount = Cents(2100),
        amountIsSure = true,
        merchant = "Bar Pepe",
        items = listOf(
            TicketItem("Pizza", Cents(1200)),
            TicketItem("Cerveza", Cents(400)),
            TicketItem("Postre", Cents(300)),
        ),
    )
    private var form by mutableStateOf<ExpenseForm?>(null)

    @Test
    fun `se marca quien tomo cada linea y el reparto se calcula solo`() {
        form = ExpenseForm.new(current(couple, me = ana), today).withTicket(ticket)
        compose.setContent {
            GastosTheme {
                ExpenseScreen(
                    isNew = true,
                    scanOnOpen = false,
                    state = ExpenseUiState(form = form, current = current(couple, me = ana)),
                    onEdit = { change -> form = form?.change() },
                    onPhoto = {},
                    onRemovePhoto = {},
                    onSave = {},
                    onDelete = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Líneas del ticket").assertIsDisplayed()
        compose.onNodeWithText("Pizza · 12,00", substring = true).assertIsDisplayed()
        // Las líneas suman 19,00 y el total es 21,00: se avisa.
        compose.onNodeWithText("Las líneas suman 19,00", substring = true).assertIsDisplayed()

        // Cada línea tiene una ficha por persona, después de la de «Pagó»: [0] es quien paga y [1], [2] y [3]
        // son la pizza, la cerveza y el postre. La pizza es solo de Ana y la cerveza solo de Luis.
        compose.onAllNodesWithText("Luis")[1].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Ana")[2].performScrollTo().performClick()
        compose.waitForIdle()

        // Ana: 12,00 + la mitad del postre = 13,50; Luis: 4,00 + 1,50 = 5,50. Sobre 21,00 en proporción: 14,92 y 6,08.
        val result = assertNotNullForm()
        assertEquals(mapOf(ana to Cents(1492), luis to Cents(608)), result.money!!.shares)
        assertEquals(SplitMode.EXACT, result.mode)
        assertEquals(ana, result.payer)
        compose.onNodeWithText("Repartir según las líneas").performScrollTo().assertIsDisplayed()
        screenshot()
    }

    private fun assertNotNullForm() = checkNotNull(form)

    private fun screenshot() {
        val file = File("build/screenshots/14-ticket-por-lineas.png").apply { parentFile!!.mkdirs() }
        compose.waitForIdle()
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
