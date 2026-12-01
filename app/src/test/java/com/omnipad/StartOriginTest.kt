package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class StartOriginTest {
    @Test fun known_isParsed() = assertEquals(StartOrigin.AUTO, StartOrigin.parse("auto"))
    @Test fun tile_isParsed() = assertEquals(StartOrigin.TILE, StartOrigin.parse("tile"))
    @Test fun widget_isParsed() = assertEquals(StartOrigin.WIDGET, StartOrigin.parse("widget"))
    @Test fun library_isParsed() = assertEquals(StartOrigin.LIBRARY, StartOrigin.parse("library"))
    @Test fun automation_isParsed() = assertEquals(StartOrigin.AUTOMATION, StartOrigin.parse("automation"))
    // A restart by the system or an older intent has no origin: treated as the app.
    @Test fun missing_isApp() = assertEquals(StartOrigin.APP, StartOrigin.parse(null))
    @Test fun unknown_isApp() = assertEquals(StartOrigin.APP, StartOrigin.parse("zzz"))
}
