package com.xantygc.gastos.domain

import java.time.Instant
import java.time.LocalDate

/**
 * Pago entre dos miembros, hecho fuera de la app. Solo cambia el saldo cuando lo confirma la otra
 * parte, es decir, quien no lo registró.
 */
data class Settlement(
    val id: String,
    val from: MemberId,
    val to: MemberId,
    val amount: Cents,
    val date: LocalDate,
    val registeredBy: MemberId,
    val status: Status = Status.Pending,
) {
    sealed interface Status {
        data object Pending : Status
        data class Confirmed(val by: MemberId, val at: Instant) : Status
        data class Rejected(val by: MemberId, val at: Instant, val reason: String? = null) : Status
    }

    /** Única persona que puede confirmar o rechazar el pago. */
    val counterparty: MemberId get() = if (registeredBy == from) to else from

    init {
        require(from != to) { "Quien paga y quien cobra tienen que ser personas distintas" }
        require(amount.isValidAmount) { "Importe fuera de rango" }
        require(registeredBy == from || registeredBy == to) {
            "Solo quien paga o quien cobra puede registrar el pago"
        }
        val resolvedBy = when (status) {
            Status.Pending -> null
            is Status.Confirmed -> status.by
            is Status.Rejected -> status.by
        }
        require(resolvedBy == null || resolvedBy == counterparty) {
            "Solo la otra parte del pago puede confirmarlo o rechazarlo"
        }
    }

    fun canBeResolvedBy(member: MemberId) = status == Status.Pending && member == counterparty

    /**
     * @throws IllegalStateException si el pago ya estaba resuelto.
     * @throws IllegalArgumentException si [by] no es la otra parte del pago.
     */
    fun confirm(by: MemberId, at: Instant): Settlement = resolve(Status.Confirmed(by, at))

    /** Lanza las mismas excepciones que [confirm]. */
    fun reject(by: MemberId, at: Instant, reason: String? = null): Settlement =
        resolve(Status.Rejected(by, at, reason))

    private fun resolve(newStatus: Status): Settlement {
        check(status == Status.Pending) { "El pago ya está resuelto" }
        return copy(status = newStatus)
    }
}
