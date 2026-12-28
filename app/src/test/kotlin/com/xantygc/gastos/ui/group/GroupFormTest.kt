package com.xantygc.gastos.ui.group

import com.xantygc.gastos.ana
import com.xantygc.gastos.couple
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.family
import com.xantygc.gastos.luis
import com.xantygc.gastos.marta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class GroupFormTest {
    @Test
    fun `un grupo nuevo empieza con dos personas y necesita todos los nombres`() {
        val empty = GroupForm()
        val (first, second) = empty.members.map { it.id }
        assertEquals(GroupFormError.MISSING_NAME, empty.error)

        val named = empty.copy(name = "Casa").withMemberName(first, "Ana")
        assertEquals(GroupFormError.MISSING_MEMBER_NAME, named.error)
        assertEquals(GroupFormError.DUPLICATE_MEMBER, named.withMemberName(second, "ana ").error)
        assertNull(named.withMemberName(second, "Luis").error)
    }

    @Test
    fun `no se añade a nadie por encima del maximo`() {
        val form = GroupForm.edit(couple)

        assertEquals(form, form.addMember())
        assertEquals(3, form.copy(maxMembers = 3).addMember().members.size)
        assertFalse(form.canLowerMax)
    }

    @Test
    fun `quien se quita queda como inactivo`() {
        val saved = GroupForm.edit(family).removeMember(marta).toGroup(family.id, previous = family)

        assertEquals(listOf(ana, luis), saved.activeMembers.map { it.id })
        assertEquals(family.members.map { it.id }, saved.members.map { it.id })
    }

    @Test
    fun `los porcentajes por defecto tienen que sumar cien`() {
        val form = GroupForm.edit(couple).withByPercent(true).withPercent(ana, "60")
        assertEquals(
            SplitRule.Percent(mapOf(ana to 6000, luis to 4000)),
            form.toGroup(couple.id, couple).defaultPercent,
        )

        assertEquals(GroupFormError.PERCENT_MISMATCH, form.copy(percents = mapOf(ana to "60", luis to "50")).error)
        assertNull(form.withByPercent(false).toGroup(couple.id, couple).defaultPercent)
    }
}
