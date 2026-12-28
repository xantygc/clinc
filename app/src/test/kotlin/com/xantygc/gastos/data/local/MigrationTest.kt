package com.xantygc.gastos.data.local

import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.MemberId
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Quien actualiza la app no puede perder lo que tenía apuntado. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `los datos de la version 0_2_0 se conservan`() = runTest {
        createVersion1 {
            execSQL("INSERT INTO groups VALUES ('casa', 'Casa', 2)")
            execSQL("INSERT INTO members VALUES ('casa', 'ana', 0, 'Ana', 1, NULL), ('casa', 'luis', 1, 'Luis', 1, NULL)")
            execSQL("INSERT INTO expenses VALUES ('1', 'casa', 'Pan', '', 'OTHER', '2026-12-27', 1000, 'EQUAL', 'ana', 1, NULL)")
            execSQL("INSERT INTO expense_parts VALUES ('1', 'ana', 1000, 500, 1), ('1', 'luis', NULL, 500, 1)")
        }
        val database = Room.databaseBuilder<GastosDatabase>(context, NAME).setDriver(AndroidSQLiteDriver()).build()
        val groups = RoomGroupRepository(database.groupDao())

        val group = groups.groups.first().single()
        assertEquals(listOf("Ana", "Luis"), group.members.map { it.name })
        assertEquals(null, group.sharing)
        val ledger = RoomLedgerRepository(groups, database.ledgerDao()).ledger("casa").first()
        assertEquals(mapOf(MemberId("ana") to Cents(500), MemberId("luis") to Cents(-500)), ledger.balances)
        database.close()
    }

    /** Crea la base de datos tal como la dejaba la versión 1, a partir del esquema guardado en git. */
    private fun createVersion1(insert: SQLiteDatabase.() -> Unit) {
        val schema = JSONObject(File("schemas/${GastosDatabase::class.qualifiedName}/1.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(NAME).also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            for (entity in schema.getJSONArray("entities").objects()) {
                val statements = listOf(entity) + (entity.optJSONArray("indices")?.objects().orEmpty())
                statements.forEach {
                    database.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                }
            }
            schema.getJSONArray("setupQueries").let { queries ->
                (0 until queries.length()).forEach { database.execSQL(queries.getString(it)) }
            }
            database.insert()
            database.version = 1
        }
    }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    private companion object {
        const val NAME = "migracion.db"
    }
}
