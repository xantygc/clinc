package com.xantygc.gastos.ui.group

import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.ui.common.formatHundredths
import com.xantygc.gastos.ui.common.parseValues
import com.xantygc.gastos.ui.common.withValue
import java.util.UUID

enum class GroupFormError { MISSING_NAME, MISSING_MEMBER_NAME, DUPLICATE_MEMBER, PERCENT_MISMATCH }

/** Lo que hay escrito en el formulario de un grupo. [members] son solo los activos. */
data class GroupForm(
    val name: String = "",
    val members: List<Member> = List(Group.MIN_MEMBERS) { newMember() },
    val maxMembers: Int = Group.MIN_MEMBERS,
    val byPercent: Boolean = false,
    val percents: Map<MemberId, String> = emptyMap(),
) {
    private val ids get() = members.map { it.id }

    val canAddMember: Boolean get() = members.size < maxMembers
    val canRemoveMember: Boolean get() = members.size > Group.MIN_MEMBERS
    val canLowerMax: Boolean get() = maxMembers > members.size

    private val defaultPercent: SplitRule.Percent?
        get() = percents.parseValues(ids)?.let { values -> SplitRule.Percent(values.mapValues { it.value.toInt() }) }

    val error: GroupFormError?
        get() {
            val names = members.map { it.name.trim().lowercase() }
            return when {
                name.isBlank() -> GroupFormError.MISSING_NAME
                names.any { it.isEmpty() } -> GroupFormError.MISSING_MEMBER_NAME
                names.toSet().size < names.size -> GroupFormError.DUPLICATE_MEMBER
                byPercent && !addsUpToWhole() -> GroupFormError.PERCENT_MISMATCH
                else -> null
            }
        }

    private fun addsUpToWhole() =
        percents.parseValues(ids)?.values?.sum() == SplitRule.Percent.WHOLE.toLong()

    fun withMemberName(id: MemberId, name: String) =
        copy(members = members.map { if (it.id == id) it.copy(name = name) else it })

    fun addMember() = if (canAddMember) copy(members = members + newMember()) else this

    fun removeMember(id: MemberId) = copy(members = members.filterNot { it.id == id }, percents = percents - id)

    fun withPercent(id: MemberId, text: String) =
        copy(percents = percents.withValue(id, text, ids, SplitRule.Percent.WHOLE.toLong()))

    fun withByPercent(enabled: Boolean) = copy(
        byPercent = enabled,
        percents = if (enabled && percents.isEmpty() && members.size == 2) ids.associateWith { "50" } else percents,
    )

    /** Quien estaba en [previous] y ya no aparece se conserva como inactivo. Exige que no haya [error]. */
    fun toGroup(id: String, previous: Group?): Group {
        val former = previous?.members.orEmpty().filter { it.id !in ids }.map { it.copy(active = false) }
        return Group(
            id = id,
            name = name.trim(),
            maxMembers = maxMembers,
            members = members.map { it.copy(name = it.name.trim()) } + former,
            defaultPercent = defaultPercent.takeIf { byPercent },
            sharing = previous?.sharing,
        )
    }

    companion object {
        private fun newMember() = Member(MemberId(UUID.randomUUID().toString()), name = "")

        fun edit(group: Group) = GroupForm(
            name = group.name,
            members = group.activeMembers,
            maxMembers = group.maxMembers,
            byPercent = group.defaultPercent != null,
            percents = group.defaultPercent?.basisPoints.orEmpty().mapValues { formatHundredths(it.value.toLong()) },
        )
    }
}
