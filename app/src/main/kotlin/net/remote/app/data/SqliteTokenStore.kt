package net.remote.app.data

import firetv.token.TokenStore

/** Keeps the token in the app's [database]. */
class SqliteTokenStore(private val database: RemoteDatabase) : TokenStore {
    override fun get(): String? = database.read { db ->
        db.rawQuery("SELECT token FROM token", null).use { if (it.moveToFirst()) it.getString(0) else null }
    }

    override fun save(token: String) = database.write { db ->
        db.execSQL("INSERT OR REPLACE INTO token (id, token) VALUES (1, ?)", arrayOf(token))
    }

    override fun clear() = database.write { db -> db.execSQL("DELETE FROM token") }
}
