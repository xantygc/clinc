package com.xantygc.gastos.domain

/** Cómo se reparte un gasto entre quienes participan en él. */
sealed interface SplitRule {
    /** Partes iguales entre [participants]. */
    data class Equal(val participants: Set<MemberId>) : SplitRule

    /** Porcentajes en centésimas de punto: 5000 es el 50 %. Tienen que sumar [WHOLE]. */
    data class Percent(val basisPoints: Map<MemberId, Int>) : SplitRule {
        companion object {
            const val WHOLE = 10_000
        }
    }

    /** Importes exactos. Tienen que sumar el total del gasto. */
    data class Exact(val amounts: Map<MemberId, Cents>) : SplitRule
}

/** Motivo por el que un reparto no se puede guardar. */
sealed interface SplitError {
    data object InvalidTotal : SplitError
    data object NoParticipants : SplitError
    data object ShareOutOfRange : SplitError

    /** [missing] es lo que falta para llegar al 100 %; negativo si sobra. */
    data class PercentMismatch(val missing: Int) : SplitError

    /** [missing] es lo que falta para llegar al total; negativo si sobra. */
    data class AmountMismatch(val missing: Cents) : SplitError
}

/** Devuelve el primer problema del reparto para ese [total], o `null` si es válido. */
fun SplitRule.validate(total: Cents): SplitError? {
    if (!total.isValidAmount) return SplitError.InvalidTotal
    return when (this) {
        is SplitRule.Equal -> SplitError.NoParticipants.takeIf { participants.isEmpty() }

        is SplitRule.Percent -> {
            val missing = SplitRule.Percent.WHOLE - basisPoints.values.sumOf { it.toLong() }
            when {
                basisPoints.isEmpty() -> SplitError.NoParticipants
                basisPoints.values.any { it !in 0..SplitRule.Percent.WHOLE } -> SplitError.ShareOutOfRange
                missing != 0L -> SplitError.PercentMismatch(missing.toInt())
                else -> null
            }
        }

        is SplitRule.Exact -> when {
            amounts.isEmpty() -> SplitError.NoParticipants
            amounts.values.any { it < Cents.ZERO || it > Cents.MAX_AMOUNT } -> SplitError.ShareOutOfRange
            else -> (total - amounts.values.sum())
                .takeIf { it != Cents.ZERO }
                ?.let(SplitError::AmountMismatch)
        }
    }
}

/**
 * Calcula la cuota de cada participante. La suma de las cuotas es siempre [total].
 *
 * Los céntimos sobrantes van a las cuotas con mayor resto. En caso de empate, primero a quien pagó
 * ([payers]) y después por identificador, para que todos los móviles obtengan el mismo resultado.
 *
 * @throws IllegalArgumentException si [validate] encuentra algún problema.
 */
fun SplitRule.sharesOf(total: Cents, payers: Set<MemberId>): Map<MemberId, Cents> {
    val error = validate(total)
    require(error == null) { "Reparto no válido: $error" }
    return when (this) {
        is SplitRule.Equal -> splitByWeight(total, participants.associateWith { 1 }, payers)
        is SplitRule.Percent -> splitByWeight(total, basisPoints, payers)
        is SplitRule.Exact -> amounts
    }
}

private fun splitByWeight(
    total: Cents,
    weights: Map<MemberId, Int>,
    payers: Set<MemberId>,
): Map<MemberId, Cents> {
    val totalWeight = weights.values.sumOf { it.toLong() }
    // total <= MAX_AMOUNT y peso <= 10 000, así que el producto cabe de sobra en un Long.
    val floors = weights.mapValues { (_, weight) -> total.value * weight / totalWeight }
    val remainders = weights.mapValues { (_, weight) -> total.value * weight % totalWeight }

    val leftover = (total.value - floors.values.sum()).toInt()
    val roundedUp = weights.keys
        .sortedWith(
            compareByDescending<MemberId> { remainders.getValue(it) }
                .thenByDescending { it in payers }
                .thenBy { it },
        )
        .take(leftover)
        .toSet()

    return floors.mapValues { (member, floor) -> Cents(if (member in roundedUp) floor + 1 else floor) }
}

/**
 * Reparto en proporción a los ingresos de cada persona: quien gana el doble, paga el doble. Los
 * porcentajes suman siempre el 100 %; la centésima de punto que sobre va a quien tenga mayor resto y,
 * en empate, por identificador, para que todos los móviles obtengan lo mismo.
 *
 * Los ingresos solo sirven para este cálculo: no forman parte del grupo ni se guardan.
 * Devuelve `null` si no hay ingresos, alguno es negativo o excede [Cents.MAX_AMOUNT], o suman cero.
 */
fun percentFromIncomes(incomes: Map<MemberId, Cents>): SplitRule.Percent? {
    if (incomes.isEmpty() || incomes.values.any { it < Cents.ZERO || it > Cents.MAX_AMOUNT }) return null
    val total = incomes.values.sum().value
    if (total <= 0) return null

    val whole = SplitRule.Percent.WHOLE.toLong()
    // ingreso <= 10 millones de euros en céntimos (1e9) y whole = 1e4: el producto cabe de sobra en un Long.
    val floors = incomes.mapValues { (_, income) -> whole * income.value / total }
    val remainders = incomes.mapValues { (_, income) -> whole * income.value % total }
    val leftover = (whole - floors.values.sum()).toInt()
    val roundedUp = incomes.keys
        .sortedWith(compareByDescending<MemberId> { remainders.getValue(it) }.thenBy { it })
        .take(leftover)
        .toSet()
    return SplitRule.Percent(floors.mapValues { (member, floor) -> (if (member in roundedUp) floor + 1 else floor).toInt() })
}

/**
 * Reparto por líneas de un ticket: cada línea se divide a partes iguales entre quienes la comparten
 * ([owners], por posición en [items]; una línea sin dueños se reparte entre [everyone]) y cada persona
 * paga en proporción a lo suyo. Si las líneas no suman el [total] (IVA aparte, propina, una línea sin
 * leer), la diferencia se reparte en proporción, así que las cuotas suman siempre exactamente el total.
 *
 * Devuelve `null` si el total no es válido, no hay líneas o alguna no tiene un importe válido.
 */
fun splitByItems(
    total: Cents,
    items: List<Cents>,
    owners: Map<Int, Set<MemberId>>,
    everyone: Set<MemberId>,
): SplitRule.Exact? {
    if (!total.isValidAmount || items.isEmpty() || everyone.isEmpty() || items.any { !it.isValidAmount }) return null
    val weights = mutableMapOf<MemberId, Long>()
    items.forEachIndexed { index, amount ->
        val shared = owners[index]?.takeIf { it.isNotEmpty() } ?: everyone
        SplitRule.Equal(shared).sharesOf(amount, payers = emptySet())
            .forEach { (member, cents) -> weights[member] = (weights[member] ?: 0L) + cents.value }
    }
    val sum = weights.values.sum()
    if (sum <= 0) return null

    // total <= 1e9 y la suma de las líneas <= 60e9: el producto cabe en un Long.
    val floors = weights.mapValues { (_, weight) -> total.value * weight / sum }
    val remainders = weights.mapValues { (_, weight) -> total.value * weight % sum }
    val leftover = (total.value - floors.values.sum()).toInt()
    val roundedUp = weights.keys
        .sortedWith(compareByDescending<MemberId> { remainders.getValue(it) }.thenBy { it })
        .take(leftover)
        .toSet()
    return SplitRule.Exact(floors.mapValues { (member, floor) -> Cents(if (member in roundedUp) floor + 1 else floor) })
}
