package net.remote.app.connection

import java.io.IOException
import remote.MacAddress

/** The MAC addresses of the devices to control. Null means the first device found. */
data class Devices(val fireTv: MacAddress? = null, val tv: MacAddress? = null)

/** Keeps the user's [Devices]. Calls may block, and throw [IOException] if the storage fails. */
interface DeviceStore {
    /** Returns null if the user has never been asked, which differs from leaving both addresses empty. */
    fun get(): Devices?

    /** Saves both addresses, replacing any existing ones. */
    fun save(devices: Devices)
}
