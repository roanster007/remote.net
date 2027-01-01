package net.remote.app.data

import net.remote.app.connection.DeviceStore
import net.remote.app.connection.Devices
import remote.MacAddress

/** Keeps the MAC addresses in the app's [database], one row for each device. */
class SqliteDeviceStore(private val database: RemoteDatabase) : DeviceStore {
    override fun get(): Devices? = database.read { db ->
        val macs = db.rawQuery("SELECT name, mac FROM device", null).use {
            buildMap { while (it.moveToNext()) put(it.getString(0), it.getString(1)?.let(MacAddress::parse)) }
        }
        if (macs.isEmpty()) null else Devices(fireTv = macs[FIRE_TV], tv = macs[TV])
    }

    override fun save(devices: Devices) = database.write { db ->
        for ((name, mac) in listOf(FIRE_TV to devices.fireTv, TV to devices.tv)) {
            db.execSQL("INSERT OR REPLACE INTO device (name, mac) VALUES (?, ?)", arrayOf(name, mac?.toString()))
        }
    }

    private companion object {
        const val FIRE_TV = "fire_tv"
        const val TV = "tv"
    }
}
