package com.xantygc.gastos.domain

@JvmInline
value class MemberId(val value: String) : Comparable<MemberId> {
    override fun compareTo(other: MemberId) = value.compareTo(other.value)
}
