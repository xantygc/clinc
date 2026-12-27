package com.xantygc.gastos.domain

/**
 * Importe en céntimos enteros. Ningún importe se guarda ni se calcula con decimales.
 *
 * Las operaciones lanzan [ArithmeticException] si se desbordan, en vez de devolver un valor erróneo.
 */
@JvmInline
value class Cents(val value: Long) : Comparable<Cents> {
    operator fun plus(other: Cents) = Cents(Math.addExact(value, other.value))
    operator fun minus(other: Cents) = Cents(Math.subtractExact(value, other.value))
    operator fun unaryMinus() = Cents(Math.negateExact(value))
    override fun compareTo(other: Cents) = value.compareTo(other.value)

    companion object {
        val ZERO = Cents(0)

        /** Tope por movimiento (10 millones de euros): evita desbordamientos al sumar datos corruptos. */
        val MAX_AMOUNT = Cents(1_000_000_000)
    }
}

fun Iterable<Cents>.sum(): Cents = fold(Cents.ZERO, Cents::plus)

/** Un movimiento tiene que ser positivo y no superar [Cents.MAX_AMOUNT]. */
val Cents.isValidAmount: Boolean get() = this > Cents.ZERO && this <= Cents.MAX_AMOUNT
