package com.xantygc.gastos.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseFilter
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.sum
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.GroupUiState
import com.xantygc.gastos.ui.balances.PendingConfirmationCard
import com.xantygc.gastos.ui.balances.balanceSummary
import com.xantygc.gastos.ui.balances.text
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.format
import com.xantygc.gastos.ui.common.formatShort
import com.xantygc.gastos.ui.common.formatTitle
import com.xantygc.gastos.ui.common.label
import java.time.YearMonth

class HomeActions(
    val onNewGroup: () -> Unit,
    val onEditGroup: () -> Unit,
    val onSelectGroup: (String) -> Unit,
    val onActAs: (MemberId) -> Unit,
    val onNewExpense: () -> Unit,
    val onScan: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onOpenSummary: () -> Unit,
    val onOpenRecurring: () -> Unit,
    val onExport: () -> Unit,
    val onOpenExpense: (String) -> Unit,
    val onOpenBalances: () -> Unit,
    val onConfirm: (Settlement) -> Unit,
    val onReject: (Settlement, String) -> Unit,
    val sharing: SharingActions?,
)

/** Solo existen si la app se ha compilado con los datos de Firebase. */
class SharingActions(val onShare: () -> Unit, val onJoin: () -> Unit, val onOpenAccount: () -> Unit)

@Composable
fun HomeScreen(state: GroupUiState, actions: HomeActions) {
    when (state) {
        GroupUiState.Loading -> Scaffold { Box(Modifier.padding(it)) }
        GroupUiState.NoGroups -> Welcome(actions.onNewGroup, actions.sharing?.onJoin)
        is GroupUiState.Ready -> GroupHome(state, actions)
    }
}

@Composable
private fun Welcome(onNewGroup: () -> Unit, onJoin: (() -> Unit)?) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Text(stringResource(R.string.welcome_text), textAlign = TextAlign.Center)
            Button(onNewGroup) { Text(stringResource(R.string.create_group)) }
            if (onJoin != null) OutlinedButton(onJoin) { Text(stringResource(R.string.have_invitation)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupHome(state: GroupUiState.Ready, actions: HomeActions) {
    val current = state.current
    var filter by remember(current.group.id) { mutableStateOf(ExpenseFilter()) }
    val expenses = remember(current.ledger) { current.ledger.expenses.filter { it.deletedAt == null } }
    val months = remember(expenses, filter) { expenses.filter(filter::matches).groupBy { YearMonth.from(it.date) } }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { GroupSelector(state, actions) },
                actions = {
                    actions.sharing?.let {
                        IconButton(it.onShare) {
                            Icon(painterResource(R.drawable.ic_share), stringResource(R.string.share_group))
                        }
                    }
                    IconButton(actions.onEditGroup) {
                        Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.edit_group))
                    }
                },
            )
        },
        floatingActionButton = {
            // La variante con parámetros text e icon oculta el texto a TalkBack.
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(actions.onScan) {
                    Icon(painterResource(R.drawable.ic_camera), stringResource(R.string.scan_ticket))
                }
                ExtendedFloatingActionButton(actions.onNewExpense) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.new_expense))
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            // Hueco al final para que los botones flotantes no tapen el último gasto.
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 152.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (current.group.sharing == null) {
                item { IdentityChip(current, actions.onActAs) }
                actions.sharing?.let { item { ShareCard(it.onShare) } }
            }
            items(current.ledger.settlements.filter { it.canBeResolvedBy(current.me) }, key = { it.id }) {
                PendingConfirmationCard(
                    current = current,
                    settlement = it,
                    onConfirm = { actions.onConfirm(it) },
                    onReject = { reason -> actions.onReject(it, reason) },
                )
            }
            item { BalanceCard(current, actions.onOpenBalances) }

            if (expenses.isNotEmpty()) {
                item { FilterBar(current, expenses, filter) { filter = it } }
            }
            if (months.isEmpty()) {
                val message = if (expenses.isEmpty()) R.string.no_expenses else R.string.no_matches
                item { Text(stringResource(message), Modifier.padding(vertical = 24.dp)) }
            }
            months.forEach { (month, expenses) ->
                item(key = month.toString()) { MonthHeader(month, expenses) }
                items(expenses, key = { it.id }) { ExpenseRow(current, it) { actions.onOpenExpense(it.id) } }
            }
        }
    }
}

@Composable
private fun GroupSelector(state: GroupUiState.Ready, actions: HomeActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.change_group)) { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.current.group.name,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null)
        }
        DropdownMenu(open, { open = false }) {
            state.groups.forEach { group ->
                DropdownMenuItem(
                    text = { Text(group.name) },
                    onClick = {
                        open = false
                        actions.onSelectGroup(group.id)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.new_group)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                onClick = {
                    open = false
                    actions.onNewGroup()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.export_data)) },
                onClick = {
                    open = false
                    actions.onExport()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.summary)) },
                onClick = {
                    open = false
                    actions.onOpenSummary()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recurring)) },
                onClick = {
                    open = false
                    actions.onOpenRecurring()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.history)) },
                onClick = {
                    open = false
                    actions.onOpenHistory()
                },
            )
            actions.sharing?.let { sharing ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.have_invitation)) },
                    onClick = {
                        open = false
                        sharing.onJoin()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.account)) },
                    onClick = {
                        open = false
                        sharing.onOpenAccount()
                    },
                )
            }
        }
    }
}

@Composable
private fun ShareCard(onShare: () -> Unit) {
    OutlinedCard(onShare, Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = null)
            Text(stringResource(R.string.share_card))
        }
    }
}

/** Mientras el grupo solo está en este móvil, permite que varias personas lo usen por turnos. */
@Composable
private fun IdentityChip(current: CurrentGroup, onActAs: (MemberId) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(stringResource(R.string.acting_as, current.nameOf(current.me))) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), contentDescription = null) },
        )
        DropdownMenu(open, { open = false }) {
            Text(
                stringResource(R.string.acting_as_help),
                modifier = Modifier.widthIn(max = 280.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
            )
            current.group.activeMembers.forEach { member ->
                DropdownMenuItem(
                    text = { Text(member.name) },
                    onClick = {
                        open = false
                        onActAs(member.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun BalanceCard(current: CurrentGroup, onOpenBalances: () -> Unit) {
    Card(
        onClick = onOpenBalances,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(current.balanceSummary().text(current), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.view_balances), style = MaterialTheme.typography.labelLarge)
            val unsent = current.ledger.unsent.size
            if (unsent > 0) {
                Text(pluralStringResource(R.plurals.unsent, unsent, unsent), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun MonthHeader(month: YearMonth, expenses: List<Expense>) {
    val total = expenses.filter { it.countsInBalance }.map { it.money.total }.sum()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle(month.formatTitle())
        Text(stringResource(R.string.month_total, total.format()), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ExpenseRow(current: CurrentGroup, expense: Expense, onClick: () -> Unit) {
    val category = stringResource(expense.category.label)
    val payers = expense.money.paidBy.keys.joinToString { current.nameOf(it) }
    val share = expense.money.shares[current.me]
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        overlineContent = if (expense.description.isEmpty()) null else ({ Text(category) }),
        content = { Text(expense.description.ifEmpty { category }) },
        supportingContent = {
            val detail = stringResource(R.string.expense_detail, payers, expense.date.formatShort())
            Text(if (expense.id in current.ledger.unsent) stringResource(R.string.unsent_detail, detail) else detail)
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(expense.money.total.format(), style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !expense.countsInBalance -> stringResource(R.string.expense_invalid)
                        share == null -> stringResource(R.string.not_your_expense)
                        else -> stringResource(R.string.your_share, share.format())
                    },
                )
            }
        },
    )
}
