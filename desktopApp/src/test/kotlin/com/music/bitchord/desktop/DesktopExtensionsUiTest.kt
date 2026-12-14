package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopExtensionsUiTest {

    @Test
    fun extensionRepoDisplayNameFormatsMornyeGithubAndHostUrls() {
        assertEquals(
            "Mornye Extensions",
            extensionRepoDisplayName("https://raw.githubusercontent.com/zarzet/Mornye/main/registry.json"),
        )
        assertEquals(
            "Mornye Extensions",
            extensionRepoDisplayName("https://mornye.example.com/registry.json"),
        )
        assertEquals(
            "Community Audio Extensions",
            extensionRepoDisplayName("https://raw.githubusercontent.com/alice/community-audio/main/registry.json"),
        )
        assertEquals(
            "Custom Extensions",
            extensionRepoDisplayName("https://github.com/alice/custom-extensions/raw/main/registry.json"),
        )
        assertEquals(
            "feeds.example.org",
            extensionRepoDisplayName("https://feeds.example.org/registry.json"),
        )
    }
}
