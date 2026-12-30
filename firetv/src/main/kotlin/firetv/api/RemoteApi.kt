package firetv.api

import firetv.FireTvConnection

/** Navigation and system keys. */
public class RemoteApi internal constructor(private val connection: FireTvConnection) {
    public fun press(action: RemoteAction): Unit = connection.command("/v1/FireTV?action=${action.wireValue}")
}

public enum class RemoteAction(internal val wireValue: String) {
    DPAD_UP("dpad_up"),
    DPAD_DOWN("dpad_down"),
    DPAD_LEFT("dpad_left"),
    DPAD_RIGHT("dpad_right"),
    SELECT("select"),
    HOME("home"),
    BACK("back"),
    MENU("menu"),
    SLEEP("sleep"),
}
