package net.remote.app.data

import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.IOException

/**
 * The app's SQLite database, in its private storage, which other apps cannot read. It is not encrypted, and
 * backups are off (see AndroidManifest.xml) so it stays on the phone.
 *
 * Create one per process and share it. Calls block, so make them off the main thread. Database errors are
 * thrown as [IOException], like every other failure while connecting.
 */
class RemoteDatabase(context: Context) {
    private val helper = object : SQLiteOpenHelper(context.applicationContext, "remote.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            // One TV means one token, so the fixed id allows a single row.
            db.execSQL("CREATE TABLE token (id INTEGER PRIMARY KEY CHECK (id = 1), token TEXT NOT NULL)")
            createDevices(db)
        }

        // Keeps the token, so that updating the app does not mean pairing again.
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) createDevices(db)
        }

        // A row with a null address means that the user left it empty. No row means that they were never asked.
        private fun createDevices(db: SQLiteDatabase) =
            db.execSQL("CREATE TABLE device (name TEXT PRIMARY KEY NOT NULL, mac TEXT)")
    }

    fun <T> read(block: (SQLiteDatabase) -> T): T = reportingErrors { block(helper.readableDatabase) }

    /** Runs [block] as one change, which is made completely or not at all. */
    fun write(block: (SQLiteDatabase) -> Unit) = reportingErrors {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            block(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun <T> reportingErrors(block: () -> T): T = try {
        block()
    } catch (e: SQLException) {
        throw IOException("Database failed", e)
    }
}
