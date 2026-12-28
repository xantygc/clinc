package com.xantygc.gastos.data.cloud

import android.os.Looper
import com.xantygc.gastos.ana
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.expense
import com.xantygc.gastos.family
import com.xantygc.gastos.luis
import com.xantygc.gastos.marta
import com.xantygc.gastos.now
import com.xantygc.gastos.today
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Varios móviles, cada uno con su base de datos y su cuenta, contra el emulador de Firebase. */
@RunWith(RobolectricTestRunner::class)
class CloudSyncTest {
    private val phones = mutableListOf<Phone>()
    private val group = family.copy(id = UUID.randomUUID().toString())
    private val equal = SplitRule.Equal(setOf(ana, luis))

    @BeforeTest
    fun setUp() = Emulator.assumeRunning()

    @AfterTest
    fun tearDown() = phones.forEach { it.close() }

    @Test
    fun `quien se une ve lo que ya habia y los gastos nuevos llegan a los dos`() = test {
        val anaPhone = phone()
        anaPhone.groups.save(group)
        val old = expense(id(), 1000, luis, equal)
        val paid = Settlement(id(), ana, luis, Cents(200), today, registeredBy = ana).confirm(luis, now)
        anaPhone.ledgers.save(group.id, old)
        anaPhone.ledgers.save(group.id, paid)

        val luisPhone = phone()
        luisPhone.join(anaPhone.invite(luis))
        assertEquals(luis, assertNotNull(luisPhone.group()?.sharing).me)
        luisPhone.awaitLedger { it.expenses == listOf(old) && it.settlements == listOf(paid) }

        val fromLuis = expense(id(), 600, luis, equal)
        luisPhone.ledgers.save(group.id, fromLuis)
        val ledger = anaPhone.awaitLedger { it.expenses.size == 2 }
        assertEquals(Cents(-600), ledger.balances[ana])
        assertEquals(ledger.balances, luisPhone.awaitLedger { it.unsent.isEmpty() }.balances)

        val corrected = fromLuis.copy(description = "Cena", deletedAt = now)
        val change = ExpenseChange.between(fromLuis, corrected, id(), ana, now)
        anaPhone.ledgers.save(group.id, corrected, change)
        luisPhone.awaitLedger { corrected in it.expenses }
        // El historial llega igual que el gasto, y no cuenta como «sin enviar».
        assertEquals(listOf(change), luisPhone.awaitHistory { it.isNotEmpty() })
    }

    @Test
    fun `solo la otra parte confirma un pago, tambien en el servidor`() = test {
        val (anaPhone, luisPhone) = sharedPhones()
        val pending = Settlement(id(), luis, ana, Cents(500), today, registeredBy = luis)
        luisPhone.ledgers.save(group.id, pending)
        anaPhone.awaitLedger { it.settlements == listOf(pending) }

        // Una app manipulada que confirma su propio pago: el servidor lo rechaza y se deshace.
        luisPhone.ledgers.save(group.id, pending.confirm(ana, now))
        luisPhone.awaitLedger { it.unsent.isEmpty() && it.settlements == listOf(pending) }

        anaPhone.ledgers.save(group.id, pending.confirm(ana, now))
        assertEquals(Cents(500), luisPhone.awaitLedger { it.settlements == listOf(pending.confirm(ana, now)) }.balances[luis])
    }

    @Test
    fun `lo apuntado sin conexion se envia al abrir la app y no se duplica`() = test {
        val (anaPhone, luisPhone) = sharedPhones()
        luisPhone.stop()
        val offline = expense(id(), 700, luis, equal)
        luisPhone.ledgers.save(group.id, offline)
        assertEquals(setOf(offline.id), luisPhone.ledger().unsent)
        val meanwhile = expense(id(), 300, ana, equal)
        anaPhone.ledgers.save(group.id, meanwhile)
        anaPhone.awaitLedger { it.unsent.isEmpty() }

        luisPhone.start()
        val expected = setOf(offline, meanwhile)
        luisPhone.awaitLedger { it.expenses.toSet() == expected && it.unsent.isEmpty() }
        anaPhone.awaitLedger { it.expenses.toSet() == expected && it.expenses.size == 2 }
    }

    @Test
    fun `una invitacion sirve una sola vez y no vale inventarse el codigo`() = test {
        val anaPhone = phone()
        anaPhone.groups.save(group)
        val invitation = anaPhone.invite(luis)
        val luisPhone = phone()
        val intruder = phone()
        val seen = intruder.cloud.groups.findInvitation(invitation.code)
        assertEquals("Casa" to "Ana", seen.groupName to seen.inviterName)

        luisPhone.join(invitation)
        assertEquals(CloudError.INVITATION_EXPIRED, errorOf { intruder.join(invitation) })
        assertEquals(CloudError.INVITATION_NOT_FOUND, errorOf { intruder.cloud.groups.findInvitation("ZZZZZZZZ") })
        assertNull(intruder.group())
    }

    @Test
    fun `los cambios del grupo llegan a todos y los simultaneos se conservan`() = test {
        val (anaPhone, luisPhone) = sharedPhones()
        val before = assertNotNull(anaPhone.group())
        val luisBefore = assertNotNull(luisPhone.group())
        luisPhone.cloud.groups.save(luisBefore.copy(name = "Piso"), luisBefore)
        // Ana había abierto la edición antes de que llegara el cambio de Luis.
        anaPhone.cloud.groups.save(
            before.copy(members = before.members.map { if (it.id == marta) it.copy(name = "Marta G.") else it }),
            before,
        )
        for (phone in listOf(anaPhone, luisPhone)) {
            phone.awaitGroup { it?.name == "Piso" && it.members.last().name == "Marta G." }
        }
    }

    @Test
    fun `quien sale o es quitado deja de tener el grupo y los demas conservan sus gastos`() = test {
        val (anaPhone, luisPhone) = sharedPhones()
        val martaPhone = phone()
        martaPhone.join(anaPhone.invite(marta))
        val saved = expense(id(), 900, ana, SplitRule.Equal(setOf(ana)))
        anaPhone.ledgers.save(group.id, saved)
        luisPhone.awaitLedger { it.expenses == listOf(saved) }

        luisPhone.cloud.groups.leave(group.id)
        assertNull(luisPhone.group())
        val left = anaPhone.awaitGroup { current -> current!!.members.none { it.id == luis && it.active } }!!

        anaPhone.cloud.groups.save(
            left.copy(members = left.members.map { if (it.id == marta) it.copy(active = false) else it }),
            left,
        )
        martaPhone.awaitGroup { it == null }
        assertEquals(listOf(saved), anaPhone.ledger().expenses)
    }

    @Test
    fun `borrar la cuenta deja sus gastos como antiguo miembro y los demas siguen igual`() = test {
        val (anaPhone, luisPhone) = sharedPhones()
        val paid = expense(id(), 900, luis, equal)
        luisPhone.ledgers.save(group.id, paid)
        anaPhone.awaitLedger { it.expenses == listOf(paid) }
        luisPhone.awaitLedger { it.unsent.isEmpty() }

        // Con una contraseña que no es la suya no se borra nada.
        assertEquals(CloudError.WRONG_CREDENTIALS, errorOf { luisPhone.deleteAccount("otra-contraseña") })
        assertNotNull(luisPhone.group())

        luisPhone.deleteAccount()
        assertNull(luisPhone.group())
        assertNull(luisPhone.cloud.accounts.account.value)
        val left = anaPhone.awaitGroup { current -> current!!.members.any { it.id == luis && !it.active } }!!
        assertEquals("Antiguo miembro", left.members.single { it.id == luis }.name)
        assertEquals(listOf(paid), anaPhone.ledger().expenses)
        // Esa cuenta ya no existe: no puede volver a entrar.
        assertEquals(CloudError.WRONG_CREDENTIALS, errorOf { luisPhone.cloud.accounts.signIn(luisPhone.email, Phone.PASSWORD) })
    }

    @Test
    fun `quien borra la cuenta siendo la unica persona del grupo se lleva el grupo entero`() = test {
        val anaPhone = phone()
        anaPhone.groups.save(group)
        anaPhone.ledgers.save(group.id, expense(id(), 900, ana, equal))
        anaPhone.ledgers.save(group.id, Settlement(id(), ana, luis, Cents(100), today, registeredBy = ana))
        // El grupo solo está en el servidor cuando se comparte.
        anaPhone.invite(luis)
        anaPhone.awaitLedger { it.unsent.isEmpty() }
        assertEquals(true, Emulator.exists("groups/${group.id}"))

        anaPhone.deleteAccount()
        assertEquals(false, Emulator.exists("groups/${group.id}"))
        assertNull(anaPhone.group())
    }

    @Test
    fun `al cerrar sesion se quita el grupo y al volver a entrar se recupera entero`() = test {
        val anaPhone = phone()
        anaPhone.groups.save(group)
        val saved = expense(id(), 900, ana, equal)
        anaPhone.ledgers.save(group.id, saved)
        anaPhone.invite(luis)

        anaPhone.cloud.accounts.signOut()
        assertNull(anaPhone.group())
        anaPhone.cloud.accounts.signIn(anaPhone.email, Phone.PASSWORD)
        anaPhone.awaitGroup { it != null }
        anaPhone.awaitLedger { it.expenses == listOf(saved) }
    }

    private suspend fun sharedPhones(): Pair<Phone, Phone> {
        val anaPhone = phone()
        anaPhone.groups.save(group)
        val luisPhone = phone()
        luisPhone.join(anaPhone.invite(luis))
        return anaPhone to luisPhone
    }

    private suspend fun phone() = Phone(group.id).also(phones::add).apply { signUpAndStart() }

    private suspend fun errorOf(action: suspend () -> Unit) = assertFailsWith<CloudException> { action() }.error

    private fun id() = UUID.randomUUID().toString()

    /** Firebase responde en el hilo principal, que aquí hay que ir vaciando a mano. */
    private fun test(body: suspend () -> Unit) = runBlocking {
        val running = CoroutineScope(Dispatchers.Default).async { withTimeout(60.seconds) { body() } }
        while (!running.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(5)
        }
        running.await()
    }
}
