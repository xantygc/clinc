package com.xantygc.gastos.ui.export

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.GroupExport
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.domain.buildCsv
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ExportResult { DONE, FAILED }

/** Escribe en un archivo elegido por la persona todo lo que hay en este móvil, en CSV. */
class ExportViewModel(
    private val groups: GroupRepository,
    private val ledgers: LedgerRepository,
    private val sessions: SessionRepository,
    private val resolver: ContentResolver,
    private val categoryLabel: (Category) -> String,
) : ViewModel() {
    private val mutableResult = MutableStateFlow<ExportResult?>(null)
    val result: StateFlow<ExportResult?> = mutableResult.asStateFlow()

    fun consumeResult() {
        mutableResult.value = null
    }

    fun export(file: Uri) {
        viewModelScope.launch {
            val session = sessions.session.first()
            val exports = groups.groups.first().map { group ->
                val me = group.sharing?.me
                    ?: group.activeMembers.find { it.id == session.identities[group.id] }?.id
                    ?: group.activeMembers.first().id
                GroupExport(group, me, ledgers.ledger(group.id).first())
            }
            val text = buildCsv(exports, categoryLabel)
            val ok = withContext(Dispatchers.IO) {
                try {
                    // «wt» vacía el archivo antes de escribir, por si se elige uno que ya existía.
                    resolver.openOutputStream(file, "wt")?.use { it.write(text.toByteArray()) } != null
                } catch (_: IOException) {
                    false
                }
            }
            mutableResult.value = if (ok) ExportResult.DONE else ExportResult.FAILED
        }
    }
}
