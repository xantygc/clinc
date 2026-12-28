package com.xantygc.gastos.domain

/**
 * Persona de un grupo. Quien sale queda con [active] a `false`, porque sus movimientos siguen contando.
 * [hasAccount] indica si ya entra en el grupo desde su propio móvil.
 */
data class Member(val id: MemberId, val name: String, val active: Boolean = true, val hasAccount: Boolean = false)

/** Datos de un grupo compartido. [me] es la persona vinculada a la cuenta con la que se usa la app. */
data class Sharing(val me: MemberId, val canRemoveAccounts: Boolean)

/**
 * Grupo de personas que comparten gastos.
 *
 * [defaultPercent] es el reparto que se propone en los gastos nuevos; `null` significa a partes
 * iguales. Cambiarlo no afecta a los gastos ya guardados.
 *
 * [sharing] es `null` mientras el grupo solo existe en este móvil.
 */
data class Group(
    val id: String,
    val name: String,
    val maxMembers: Int,
    val members: List<Member>,
    val defaultPercent: SplitRule.Percent? = null,
    val sharing: Sharing? = null,
) {
    val activeMembers: List<Member> get() = members.filter { it.active }

    init {
        require(name.isNotBlank()) { "El grupo necesita un nombre" }
        require(members.all { it.name.isNotBlank() }) { "Todos los miembros necesitan un nombre" }
        require(members.distinctBy { it.id }.size == members.size) { "Hay miembros repetidos" }
        require(maxMembers >= MIN_MEMBERS) { "Un grupo es de $MIN_MEMBERS personas o más" }
        require(activeMembers.size in 1..maxMembers) { "Número de miembros fuera de rango" }
        if (defaultPercent != null) {
            require(defaultPercent.validate(Cents.MAX_AMOUNT) == null) { "Los porcentajes no suman 100 %" }
            require(activeMembers.map { it.id }.containsAll(defaultPercent.basisPoints.keys)) {
                "El reparto por defecto solo puede incluir a miembros activos"
            }
        }
    }

    fun defaultRule(): SplitRule =
        defaultPercent ?: SplitRule.Equal(activeMembers.mapTo(mutableSetOf()) { it.id })

    companion object {
        const val MIN_MEMBERS = 2
    }
}
