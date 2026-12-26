package io.legado.app.help.readaloud.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class FishAudioModelCatalogTest {

    @Test
    fun `parse extracts only TTS models with free flag`() {
        val markdown = """
            ### Text-to-Speech (TTS) Models

            | Model Name | Price (USD) |
            | - | - |
            | `s3-pro` (recommended) | \\$15.00 / M UTF-8 bytes |
            | `s3-pro-free` | \\$0.00 / M UTF-8 bytes |
            | `drama-3` | \\$50.00 / M UTF-8 bytes |
            | `s2.1-pro` | \\$15.00 / M UTF-8 bytes |
            | `s2-pro` | \\$15.00 / M UTF-8 bytes |
            | `s1` (deprecated) | \\$15.00 / M UTF-8 bytes |

            ### Automatic Speech Recognition (ASR) Models

            | Model Name | Price (USD) |
            | - | - |
            | `transcribe-2-pro` | \$0.16 / audio hour |

            ### Duplex API

            | `live-3` | \$1.00 / session hour |
        """.trimIndent()

        assertEquals(
            listOf(
                FishAudioModelOption("s3-pro", free = false),
                FishAudioModelOption("s3-pro-free", free = true),
                FishAudioModelOption("drama-3", free = false),
                FishAudioModelOption("s2.1-pro", free = false),
                FishAudioModelOption("s2-pro", free = false),
                FishAudioModelOption("s1", free = false),
            ),
            FishAudioModelCatalog.parse(markdown),
        )
    }

    @Test
    fun `parse handles unescaped dollar signs and returns empty on unknown format`() {
        val markdown = "| `s4-pro-free` | $0.00 / M UTF-8 bytes |"
        assertEquals(listOf(FishAudioModelOption("s4-pro-free", free = true)), FishAudioModelCatalog.parse(markdown))
        assertEquals(emptyList<FishAudioModelOption>(), FishAudioModelCatalog.parse("no pricing table"))
    }
}
