package com.xantygc.gastos.ui.account

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.xantygc.gastos.domain.Account
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.Reauthentication
import com.xantygc.gastos.ui.theme.GastosTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp-xhdpi")
class LoginScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val accounts = FakeAccounts()
    private var skipped = false

    private fun show(googleClientId: String? = null) {
        val viewModel = AccountViewModel(accounts)
        compose.setContent { GastosTheme { LoginScreen(viewModel, googleClientId, "Clinc!") { skipped = true } } }
    }

    @Test
    fun `lo primero que se ve es el logotipo, la bienvenida y las formas de entrar`() {
        show()

        compose.onNodeWithContentDescription("Logotipo", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Bienvenido a Clinc!").assertIsDisplayed()
        compose.onNodeWithText("Entra para compartir los gastos", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Correo").assertIsDisplayed()
        compose.onNodeWithText("Entrar").assertIsDisplayed()
        compose.onNodeWithText("No tengo cuenta").assertIsDisplayed()
        compose.onNodeWithText("Continuar sin cuenta").assertIsDisplayed()
        // Sin el identificador de Google no se ofrece un botón que no podría funcionar.
        assertEquals(0, compose.onAllNodesWithText("Continuar con Google").fetchSemanticsNodes().size)
    }

    @Test
    fun `con Google configurado se ofrece entrar con Google`() {
        show(googleClientId = "id")
        compose.onNodeWithText("Continuar con Google").assertIsDisplayed()
    }

    @Test
    fun `se puede seguir sin cuenta`() {
        show()
        compose.onNodeWithText("Continuar sin cuenta").performScrollTo().performClick()
        assertTrue(skipped)
    }

    @Test
    fun `registrarse con correo y contrasena pide confirmar el correo`() {
        show()
        compose.onNodeWithText("No tengo cuenta").performClick()
        compose.onNodeWithText("Correo").performTextInput("ana@example.com")
        compose.onNodeWithText("Contraseña (8 caracteres o más)").performTextInput("12345678")
        compose.onNodeWithText("Crear mi cuenta").performScrollTo().performClick()

        compose.waitUntil { compose.onAllNodes(hasText("Confirma tu correo")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("ana@example.com" to "12345678", accounts.signedUp)
        // Con el correo sin confirmar sigue pudiendo salir sin cuenta.
        compose.onNodeWithText("Continuar sin cuenta").assertIsDisplayed()
    }

    @Test
    fun `un fallo al entrar se explica en pantalla`() {
        accounts.failWith = CloudError.WRONG_CREDENTIALS
        show()
        compose.onNodeWithText("Correo").performTextInput("ana@example.com")
        compose.onNodeWithText("Contraseña").performTextInput("mala")
        compose.onNodeWithText("Entrar").performClick()

        compose.waitUntil { compose.onAllNodes(hasText("El correo o la contraseña no son correctos")).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(skipped)
    }

    @Test
    fun `la eleccion de seguir sin cuenta se recuerda`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val preferences = context.getSharedPreferences("prueba", android.content.Context.MODE_PRIVATE)
        val choice = LoginChoice(preferences)
        assertFalse(choice.skipped.value)

        choice.setSkipped(true)
        assertTrue(LoginChoice(preferences).skipped.value)
        choice.setSkipped(false)
        assertFalse(LoginChoice(preferences).skipped.value)
    }

    private class FakeAccounts : AccountRepository {
        private val state = MutableStateFlow<Account?>(null)
        var signedUp: Pair<String, String>? = null
        var failWith: CloudError? = null
        override val account: StateFlow<Account?> = state

        private fun failIfAsked() = failWith?.let { throw CloudException(it) }

        override suspend fun signIn(email: String, password: String) = failIfAsked() ?: Unit
        override suspend fun signUp(email: String, password: String) {
            failIfAsked()
            signedUp = email to password
            state.value = Account("uid", email, verified = false)
        }
        override suspend fun signInWithGoogle(idToken: String) = Unit
        override suspend fun sendVerification() = Unit
        override suspend fun sendPasswordReset(email: String) = Unit
        override suspend fun refresh() = Unit
        override suspend fun delete(proof: Reauthentication, formerMemberName: String) = Unit
        override suspend fun signOut() { state.value = null }
    }
}
