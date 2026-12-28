package com.xantygc.gastos.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Formulario a pantalla completa: título, volver y botón Guardar siempre visible encima del teclado. */
@Composable
fun FormScaffold(
    title: String,
    canSave: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ScreenScaffold(
        title = title,
        onBack = onBack,
        bottom = {
            Button(onSave, Modifier.fillMaxWidth().padding(16.dp), enabled = canSave) {
                Text(stringResource(R.string.save))
            }
        },
        content = content,
    )
}

/** Pantalla con título, volver y contenido que se desplaza, con [bottom] fijo debajo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    bottom: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
            bottom()
        }
    }
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun AmountField(value: String, isValid: Boolean, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val showError = value.isNotBlank() && !isValid
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.amount)) },
        suffix = { Text("€") },
        textStyle = MaterialTheme.typography.headlineMedium,
        isError = showError,
        supportingText = if (showError) ({ Text(stringResource(R.string.amount_invalid)) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
    )
}

/** Elegir una opción entre varias. */
@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(option == selected, { onSelect(option) }, { Text(label(option)) })
        }
    }
}

/** Una cantidad por persona: porcentajes o euros. */
@Composable
fun MemberValueFields(
    members: List<Member>,
    values: Map<MemberId, String>,
    suffix: String,
    onChange: (MemberId, String) -> Unit,
) {
    members.forEach { member ->
        OutlinedTextField(
            value = values[member.id].orEmpty(),
            onValueChange = { onChange(member.id, it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(member.name) },
            suffix = { Text(suffix) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(date: LocalDate, onChange: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({ open = true }) { Text(stringResource(R.string.date, date.formatLong())) }
    if (!open) return

    // El calendario trabaja con la medianoche UTC del día elegido.
    val picker = rememberDatePickerState(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton({
                picker.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                open = false
            }) { Text(stringResource(R.string.accept)) }
        },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(picker) }
}

@get:StringRes
val Category.label: Int
    get() = when (this) {
        Category.GROCERIES -> R.string.category_groceries
        Category.RESTAURANTS -> R.string.category_restaurants
        Category.HOME -> R.string.category_home
        Category.UTILITIES -> R.string.category_utilities
        Category.TRANSPORT -> R.string.category_transport
        Category.HEALTH -> R.string.category_health
        Category.CHILDREN -> R.string.category_children
        Category.LEISURE -> R.string.category_leisure
        Category.TRAVEL -> R.string.category_travel
        Category.OTHER -> R.string.category_other
    }
