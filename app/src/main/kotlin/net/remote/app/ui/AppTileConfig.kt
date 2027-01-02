package net.remote.app.ui

import android.content.res.Resources
import androidx.annotation.DrawableRes
import net.remote.app.R
import org.xmlpull.v1.XmlPullParser

/** An app that can be opened on the TV, as listed in `res/xml/app_tiles.xml`. */
class AppTile(val name: String, val packageName: String, @param:DrawableRes val logo: Int)

/** Reads the tiles in the order of the file. `AppTileConfigTest` checks the file, so mistakes do not get this far. */
fun Resources.readAppTiles(): List<AppTile> = buildList {
    getXml(R.xml.app_tiles).use { xml ->
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG || xml.name != "app") continue
            add(
                AppTile(
                    name = xml.getAttributeValue(null, "name"),
                    packageName = xml.getAttributeValue(null, "package"),
                    logo = xml.getAttributeResourceValue(null, "logo", 0),
                ),
            )
        }
    }
}
