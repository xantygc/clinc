package com.xantygc.gastos.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.xantygc.gastos.GastosApplication
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.ui.balances.BalancesScreen
import com.xantygc.gastos.ui.expense.ExpenseScreen
import com.xantygc.gastos.ui.expense.ExpenseViewModel
import com.xantygc.gastos.ui.group.GroupFormScreen
import com.xantygc.gastos.ui.group.GroupFormViewModel
import com.xantygc.gastos.ui.home.HomeActions
import com.xantygc.gastos.ui.home.HomeScreen
import com.xantygc.gastos.ui.payment.PaymentScreen
import com.xantygc.gastos.ui.payment.PaymentViewModel
import kotlinx.serialization.Serializable

// No pueden ser privadas: la librería de navegación las lee por reflexión.
@Serializable
internal data object HomeRoute

@Serializable
internal data object BalancesRoute

/** Edita el grupo abierto o crea uno nuevo. */
@Serializable
internal data class GroupFormRoute(val editCurrent: Boolean)

/** Sin [expenseId] es un gasto nuevo. */
@Serializable
internal data class ExpenseRoute(val expenseId: String? = null)

/** [withMember] es la persona con la que se liquida, si se sabe. */
@Serializable
internal data class PaymentRoute(val withMember: String? = null)

@Composable
fun GastosNavHost(app: GastosApplication) {
    val nav = rememberNavController()
    // Se crea fuera del NavHost para que el inicio y los saldos compartan el mismo estado.
    val groupViewModel = viewModel { GroupViewModel(app.groupRepository, app.ledgerRepository, app.sessionRepository) }
    val source = CurrentGroupSource(app.groupRepository, app.ledgerRepository, app.sessionRepository)

    NavHost(nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            val state by groupViewModel.state.collectAsStateWithLifecycle()
            HomeScreen(
                state = state,
                actions = HomeActions(
                    onNewGroup = { nav.open(GroupFormRoute(editCurrent = false)) },
                    onEditGroup = { nav.open(GroupFormRoute(editCurrent = true)) },
                    onSelectGroup = groupViewModel::selectGroup,
                    onActAs = groupViewModel::actAs,
                    onNewExpense = { nav.open(ExpenseRoute()) },
                    onOpenExpense = { nav.open(ExpenseRoute(it)) },
                    onOpenBalances = { nav.open(BalancesRoute) },
                    onConfirm = groupViewModel::confirm,
                    onReject = groupViewModel::reject,
                ),
            )
        }
        composable<BalancesRoute> {
            val state by groupViewModel.state.collectAsStateWithLifecycle()
            (state as? GroupUiState.Ready)?.let { ready ->
                BalancesScreen(
                    current = ready.current,
                    onBack = nav.goBack(),
                    onRegisterPayment = { nav.open(PaymentRoute(it?.value)) },
                    onConfirm = groupViewModel::confirm,
                    onReject = groupViewModel::reject,
                )
            }
        }
        composable<GroupFormRoute> { entry ->
            val editCurrent = entry.toRoute<GroupFormRoute>().editCurrent
            val viewModel = viewModel { GroupFormViewModel(editCurrent, source, app.groupRepository, app.sessionRepository) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            CloseWhen(state.done, nav)
            GroupFormScreen(!editCurrent, state, viewModel::edit, viewModel::save, nav.goBack())
        }
        composable<ExpenseRoute> { entry ->
            val expenseId = entry.toRoute<ExpenseRoute>().expenseId
            val viewModel = viewModel { ExpenseViewModel(expenseId, source, app.ledgerRepository) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            CloseWhen(state.done, nav)
            ExpenseScreen(expenseId == null, state, viewModel::edit, viewModel::save, viewModel::delete, nav.goBack())
        }
        composable<PaymentRoute> { entry ->
            val with = entry.toRoute<PaymentRoute>().withMember?.let(::MemberId)
            val viewModel = viewModel { PaymentViewModel(with, source, app.ledgerRepository) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            CloseWhen(state.done, nav)
            PaymentScreen(state, viewModel::edit, viewModel::save, nav.goBack())
        }
    }
}

/** Con `launchSingleTop`, un doble toque no abre dos veces la misma pantalla. */
private fun NavController.open(route: Any) = navigate(route) { launchSingleTop = true }

/** Vuelve solo si la pantalla sigue delante: un doble toque no puede vaciar la pila y dejar la app en blanco. */
@Composable
private fun NavController.goBack(): () -> Unit {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return { if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) popBackStack() }
}

@Composable
private fun CloseWhen(done: Boolean, nav: NavController) {
    LaunchedEffect(done) { if (done) nav.popBackStack() }
}
