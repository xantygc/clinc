package com.xantygc.gastos.domain

/** Categoría de un gasto. El nombre de cada constante se guarda en la base de datos: no renombrar. */
enum class Category {
    GROCERIES,
    RESTAURANTS,
    HOME,
    UTILITIES,
    TRANSPORT,
    HEALTH,
    CHILDREN,
    LEISURE,
    TRAVEL,
    OTHER,
}
