package net.remote.app.data

import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import firetv.token.TokenStore
import java.io.IOException

/**
 * Keeps the token in a SQLite database in the app's private storage, which other apps cannot read. It is
 * not encrypted, and backups are off (see AndroidManifest.xml) so it stays on the phone.
 *
 * Create one per process and share it. Calls block, so make them off the main thread. Database errors are
 * thrown as [IOException], like every other failure while connecting.
 */
class SqliteTokenStore(context: Context) : TokenStore {

    private val helper = object : SQLiteOpenHelper(context.applicationContext, "remote.db", null, 1) {
        // One TV means one token, so the fixed id allows a single row.
        override fun onCreate(db: SQLiteDatabase) =
            db.execSQL("CREATE TABLE token (id INTEGER PRIMARY KEY CHECK (id = 1), token TEXT NOT NULL)")

        // Version 1 is the first, so there is nothing to upgrade from yet.
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    override fun get(): String? = reportingErrors {
        helper.readableDatabase.rawQuery("SELECT token FROM token", null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    override fun save(token: String) = reportingErrors {
        helper.writableDatabase.execSQL("INSERT OR REPLACE INTO token (id, token) VALUES (1, ?)", arrayOf(token))
    }

    private fun <T> reportingErrors(block: () -> T): T = try {
        block()
    } catch (e: SQLException) {
        throw IOException("Token database failed", e)
    }
}
