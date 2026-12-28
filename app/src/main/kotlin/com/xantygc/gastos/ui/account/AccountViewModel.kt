package com.xantygc.gastos.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.Account
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AccountNotice { RESET_SENT, VERIFICATION_SENT, NOT_VERIFIED_YET }

/** [creating] distingue crear una cuenta de entrar en una que ya existe. */
data class AccountUiState(
    val email: String = "",
    val password: String = "",
    val creating: Boolean = false,
    val busy: Boolean = false,
    val error: CloudError? = null,
    val notice: AccountNotice? = null,
) {
    private val hasEmail get() = '@' in email

    val canSubmit: Boolean
        get() = !busy && hasEmail && if (creating) password.length >= MIN_PASSWORD else password.isNotEmpty()
    val canReset: Boolean get() = !busy && hasEmail

    private companion object {
        const val MIN_PASSWORD = 8
    }
}

class AccountViewModel(private val accounts: AccountRepository) : ViewModel() {
    val account: StateFlow<Account?> = accounts.account

    private val mutableState = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = mutableState.asStateFlow()

    fun edit(change: AccountUiState.() -> AccountUiState) =
        mutableState.update { it.change().copy(error = null, notice = null) }

    fun submit() {
        val form = state.value
        if (!form.canSubmit) return
        val email = form.email.trim()
        run {
            if (form.creating) accounts.signUp(email, form.password) else accounts.signIn(email, form.password)
            mutableState.value = AccountUiState()
            null
        }
    }

    /** [requestToken] devuelve `null` si se cancela. */
    fun signInWithGoogle(requestToken: suspend () -> String?) = run {
        requestToken()?.let { accounts.signInWithGoogle(it) }
        null
    }

    fun resetPassword() = run {
        accounts.sendPasswordReset(state.value.email.trim())
        AccountNotice.RESET_SENT
    }

    fun resendVerification() = run {
        accounts.sendVerification()
        AccountNotice.VERIFICATION_SENT
    }

    fun checkVerification() = run {
        accounts.refresh()
        AccountNotice.NOT_VERIFIED_YET.takeIf { account.value?.verified == false }
    }

    fun signOut() = run {
        accounts.signOut()
        null
    }

    /** Una operación cada vez. [action] devuelve el aviso que hay que mostrar al terminar. */
    private fun run(action: suspend () -> AccountNotice?) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val notice = action()
                mutableState.update { it.copy(busy = false, notice = notice) }
            } catch (e: CloudException) {
                mutableState.update { it.copy(busy = false, error = e.error) }
            }
        }
    }
}
