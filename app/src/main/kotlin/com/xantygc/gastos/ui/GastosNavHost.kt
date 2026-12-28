package com.xantygc.gastos.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.xantygc.gastos.GastosApplication
import com.xantygc.gastos.R
import com.xantygc.gastos.data.cloud.Cloud
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.ui.account.AccountScreen
import com.xantygc.gastos.ui.account.AccountViewModel
import com.xantygc.gastos.ui.account.RequireAccount
import com.xantygc.gastos.ui.balances.BalancesScreen
import com.xantygc.gastos.ui.common.ScreenScaffold
import com.xantygc.gastos.ui.expense.ExpenseScreen
import com.xantygc.gastos.ui.expense.ExpenseViewModel
import com.xantygc.gastos.ui.group.GroupFormScreen
import com.xantygc.gastos.ui.group.GroupFormViewModel
import com.xantygc.gastos.ui.history.HistoryScreen
import com.xantygc.gastos.ui.home.HomeActions
import com.xantygc.gastos.ui.home.HomeScreen
import com.xantygc.gastos.ui.home.SharingActions
import com.xantygc.gastos.ui.payment.PaymentScreen
import com.xantygc.gastos.ui.payment.PaymentViewModel
import com.xantygc.gastos.ui.sharing.JoinGroup
import com.xantygc.gastos.ui.sharing.JoinViewModel
import com.xantygc.gastos.ui.sharing.ShareGroup
import com.xantygc.gastos.ui.sharing.ShareViewModel
import kotlinx.serialization.Serializable

// No pueden ser privadas: la librería de navegación las lee por reflexión.
@Serializable
internal data object HomeRoute

@Serializable
internal data object BalancesRoute

/** Edita el grupo abierto o crea uno nuevo. */
@Serializable
internal data class GroupFormRoute(val editCurrent: Boolean)

/** Sin [expenseId] es un gasto nuevo. Con [scan] se abre directamente el escáner de tickets. */
@Serializable
internal data class ExpenseRoute(val expenseId: String? = null, val scan: Boolean = false)

@Serializable
internal data object HistoryRoute

/** [withMember] es la persona con la que se liquida, si se sabe. */
@Serializable
internal data class PaymentRoute(val withMember: String? = null)

@Serializable
internal data object AccountRoute

@Serializable
internal data object ShareRoute

@Serializable
internal data object JoinRoute

@Composable
fun GastosNavHost(app: GastosApplication) {
    val nav = rememberNavController()
    // Se crea fuera del NavHost para que el inicio y los saldos compartan el mismo estado.
    val groupViewModel = viewModel { GroupViewModel(app.groupRepository, app.ledgerRepository, app.sessionRepository) }
    val source = CurrentGroupSource(app.groupRepository, app.ledgerRepository, app.sessionRepository)
    val cloud = app.cloud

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
                    onScan = { nav.open(ExpenseRoute(scan = true)) },
                    onOpenHistory = { nav.open(HistoryRoute) },
                    onOpenExpense = { nav.open(ExpenseRoute(it)) },
                    onOpenBalances = { nav.open(BalancesRoute) },
                    onConfirm = groupViewModel::confirm,
                    onReject = groupViewModel::reject,
                    sharing = cloud?.let {
                        SharingActions(
                            onShare = { nav.open(ShareRoute) },
                            onJoin = { nav.open(JoinRoute) },
                            onOpenAccount = { nav.open(AccountRoute) },
                        )
                    },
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
        composable<HistoryRoute> {
            val state by groupViewModel.state.collectAsStateWithLifecycle()
            (state as? GroupUiState.Ready)?.let { ready ->
                val history = remember(ready.current.group.id) { app.ledgerRepository.history(ready.current.group.id) }
                val changes by history.collectAsStateWithLifecycle(emptyList())
                HistoryScreen(ready.current, changes, nav.goBack())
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
            val (expenseId, scan) = entry.toRoute<ExpenseRoute>()
            val viewModel = viewModel { ExpenseViewModel(expenseId, source, app.ledgerRepository, app.receipts) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            CloseWhen(state.done, nav)
            ExpenseScreen(
                isNew = expenseId == null,
                scanOnOpen = scan,
                state = state,
                onEdit = viewModel::edit,
                onPhoto = viewModel::scan,
                onRemovePhoto = viewModel::removeReceipt,
                onSave = viewModel::save,
                onDelete = viewModel::delete,
                onBack = nav.goBack(),
            )
        }
        composable<PaymentRoute> { entry ->
            val with = entry.toRoute<PaymentRoute>().withMember?.let(::MemberId)
            val viewModel = viewModel { PaymentViewModel(with, source, app.ledgerRepository) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            CloseWhen(state.done, nav)
            PaymentScreen(state, viewModel::edit, viewModel::save, nav.goBack())
        }
        if (cloud != null) sharingScreens(nav, cloud, source, app.sessionRepository)
    }
}

/** Pantallas que necesitan Firebase. Las tres piden antes iniciar sesión, si hace falta. */
private fun NavGraphBuilder.sharingScreens(
    nav: NavController,
    cloud: Cloud,
    source: CurrentGroupSource,
    sessions: SessionRepository,
) {
    composable<AccountRoute> {
        val unsentCount by cloud.groups.unsentCount.collectAsStateWithLifecycle(0)
        AccountScreen(viewModel { AccountViewModel(cloud.accounts) }, cloud.googleClientId, unsentCount, nav.goBack())
    }
    composable<ShareRoute> {
        val viewModel = viewModel { ShareViewModel(source, cloud.groups) }
        val current by viewModel.current.collectAsStateWithLifecycle()
        val state by viewModel.state.collectAsStateWithLifecycle()
        CloseWhen(state.done, nav)
        ScreenScaffold(stringResource(R.string.share_group), nav.goBack()) {
            RequireAccount(viewModel { AccountViewModel(cloud.accounts) }, cloud.googleClientId) {
                current?.let { ShareGroup(it, state, viewModel::invite, viewModel::leave) }
            }
        }
    }
    composable<JoinRoute> {
        val viewModel = viewModel { JoinViewModel(cloud.groups, sessions) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        CloseWhen(state.done, nav)
        ScreenScaffold(stringResource(R.string.join_title), nav.goBack()) {
            RequireAccount(viewModel { AccountViewModel(cloud.accounts) }, cloud.googleClientId) {
                JoinGroup(state, viewModel::editCode, viewModel::search, viewModel::join)
            }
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
