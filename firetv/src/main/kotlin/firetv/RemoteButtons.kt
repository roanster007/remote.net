package firetv

import firetv.api.RemoteAction
import remote.RemoteButton

/** Sends the Fire TV command for [button]. Blocks, and throws the same errors as [FireTvClient]. */
public fun FireTvClient.press(button: RemoteButton): Unit = when (button) {
    RemoteButton.UP -> remote.press(RemoteAction.DPAD_UP)
    RemoteButton.DOWN -> remote.press(RemoteAction.DPAD_DOWN)
    RemoteButton.LEFT -> remote.press(RemoteAction.DPAD_LEFT)
    RemoteButton.RIGHT -> remote.press(RemoteAction.DPAD_RIGHT)
    RemoteButton.SELECT -> remote.press(RemoteAction.SELECT)
    RemoteButton.BACK -> remote.press(RemoteAction.BACK)
    RemoteButton.HOME -> remote.press(RemoteAction.HOME)
    RemoteButton.MENU -> remote.press(RemoteAction.MENU)
    RemoteButton.SLEEP -> remote.press(RemoteAction.SLEEP)
    RemoteButton.REWIND -> media.rewind()
    // The TV has one command that toggles, and none that only plays or only pauses.
    RemoteButton.PLAY_PAUSE -> media.playPause()
    RemoteButton.FAST_FORWARD -> media.fastForward()
}
