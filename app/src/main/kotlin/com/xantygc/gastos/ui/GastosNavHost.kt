package com.xantygc.gastos.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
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
import com.xantygc.gastos.ui.account.LoginScreen
import com.xantygc.gastos.ui.account.DeleteAccountScreen
import com.xantygc.gastos.ui.account.DeleteAccountViewModel
import com.xantygc.gastos.ui.common.label
import com.xantygc.gastos.ui.export.ExportResult
import com.xantygc.gastos.ui.export.ExportViewModel
import java.time.LocalDate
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
import com.xantygc.gastos.ui.summary.SummaryScreen
import com.xantygc.gastos.ui.recurring.RecurringScreen
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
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

@Serializable
internal data object SummaryRoute

@Serializable
internal data object RecurringRoute

/** [withMember] es la persona con la que se liquida, si se sabe. */
@Serializable
internal data class PaymentRoute(val withMember: String? = null)

@Serializable
internal data object AccountRoute

@Serializable
internal data object DeleteAccountRoute

@Serializable
internal data object ShareRoute

@Serializable
internal data object JoinRoute

/** Con Firebase, lo primero es la pantalla de entrada; sin cuenta se puede seguir, solo en este móvil. */
@Composable
fun GastosNavHost(app: GastosApplication) {
    val cloud = app.cloud
    if (cloud == null) {
        GastosApp(app)
        return
    }
    val accountViewModel = viewModel { AccountViewModel(cloud.accounts) }
    val account by accountViewModel.account.collectAsStateWithLifecycle()
    val skipped by app.loginChoice.skipped.collectAsStateWithLifecycle()
    val verified = account?.verified == true
    // Tras entrar con una cuenta se olvida el «seguir sin cuenta»: al cerrar sesión vuelve la pantalla de entrada.
    LaunchedEffect(verified) { if (verified) app.loginChoice.setSkipped(false) }
    if (verified || skipped) {
        GastosApp(app)
    } else {
        LoginScreen(accountViewModel, cloud.googleClientId, stringResource(R.string.app_name)) { app.loginChoice.setSkipped(true) }
    }
}

@Composable
private fun GastosApp(app: GastosApplication) {
    val nav = rememberNavController()
    // Se crea fuera del NavHost para que el inicio y los saldos compartan el mismo estado.
    val groupViewModel = viewModel { GroupViewModel(app.groupRepository, app.ledgerRepository, app.sessionRepository, generator = app.recurringGenerator) }
    val source = CurrentGroupSource(app.groupRepository, app.ledgerRepository, app.sessionRepository)
    val cloud = app.cloud
    val context = LocalContext.current
    val exportViewModel = viewModel {
        ExportViewModel(app.groupRepository, app.ledgerRepository, app.sessionRepository, app.contentResolver) {
            app.getString(it.label)
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(exportViewModel::export)
    }
    val exportName = stringResource(R.string.export_file_name, LocalDate.now())
    val onExport = { exportFile.launch(exportName) }
    val exportResult by exportViewModel.result.collectAsStateWithLifecycle()
    LaunchedEffect(exportResult) {
        exportResult?.let {
            val message = if (it == ExportResult.DONE) R.string.export_done else R.string.export_failed
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            exportViewModel.consumeResult()
        }
    }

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
                    onOpenSummary = { nav.open(SummaryRoute) },
                    onOpenRecurring = { nav.open(RecurringRoute) },
                    onExport = onExport,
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
        composable<SummaryRoute> {
            val state by groupViewModel.state.collectAsStateWithLifecycle()
            (state as? GroupUiState.Ready)?.let { SummaryScreen(it.current, nav.goBack()) }
        }
        composable<RecurringRoute> {
            val state by groupViewModel.state.collectAsStateWithLifecycle()
            (state as? GroupUiState.Ready)?.let { ready ->
                val groupId = ready.current.group.id
                val items by remember(groupId) { app.recurringRepository.recurring(groupId) }.collectAsStateWithLifecycle(emptyList())
                val scope = rememberCoroutineScope()
                RecurringScreen(items, LocalDate.now(), { item -> scope.launch { app.recurringRepository.stop(item.id) } }, nav.goBack())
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
            val viewModel = viewModel { ExpenseViewModel(expenseId, source, app.ledgerRepository, app.receipts, recurring = app.recurringRepository) }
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
        if (cloud != null) sharingScreens(nav, cloud, source, app.sessionRepository, onExport)
    }
}

/** Pantallas que necesitan Firebase. Las tres piden antes iniciar sesión, si hace falta. */
private fun NavGraphBuilder.sharingScreens(
    nav: NavController,
    cloud: Cloud,
    source: CurrentGroupSource,
    sessions: SessionRepository,
    onExport: () -> Unit,
) {
    composable<AccountRoute> {
        val unsentCount by cloud.groups.unsentCount.collectAsStateWithLifecycle(0)
        AccountScreen(
            viewModel { AccountViewModel(cloud.accounts) },
            cloud.googleClientId,
            unsentCount,
            onExport = onExport,
            onDelete = { nav.open(DeleteAccountRoute) },
            onBack = nav.goBack(),
        )
    }
    composable<DeleteAccountRoute> {
        val formerName = stringResource(R.string.former_member_name)
        val viewModel = viewModel { DeleteAccountViewModel(cloud.accounts, formerName) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        // Con la cuenta borrada ya no hay nada que enseñar: se vuelve al inicio.
        LaunchedEffect(state.done) { if (state.done) nav.popBackStack(HomeRoute, inclusive = false) }
        DeleteAccountScreen(viewModel, cloud.googleClientId, nav.goBack())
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
