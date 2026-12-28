package com.xantygc.gastos.ui.common

import com.xantygc.gastos.domain.MemberId

/**
 * Cambia el valor de [id]. Entre dos personas rellena también el de la otra con lo que falta hasta
 * [whole], para no obligar a hacer la resta.
 */
fun Map<MemberId, String>.withValue(id: MemberId, text: String, members: List<MemberId>, whole: Long?): Map<MemberId, String> {
    val changed = this + (id to text)
    val other = members.singleOrNull { it != id } ?: return changed
    val value = parseHundredths(text) ?: return changed
    if (whole == null || value > whole) return changed
    return changed + (other to formatHundredths(whole - value))
}

/** Valores escritos, sin los vacíos; `null` si alguno no se entiende. */
fun Map<MemberId, String>.parseValues(members: List<MemberId>): Map<MemberId, Long>? {
    val filled = filter { (id, text) -> id in members && text.isNotBlank() }
    val parsed = filled.mapNotNull { (id, text) -> parseHundredths(text)?.let { id to it } }.toMap()
    return parsed.takeIf { it.size == filled.size }
}
